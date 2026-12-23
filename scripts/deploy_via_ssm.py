"""동일 커밋의 실행 설정과 배포 스크립트를 SSM으로 전달한다."""

import base64
import io
import json
import os
from pathlib import Path
import re
import shlex
import subprocess
import sys
import tarfile
import tempfile
import time

SSM_EXECUTION_TIMEOUT_SECONDS = 2400
SSM_WAIT_TIMEOUT_SECONDS = 2700
AWS_CLI_TIMEOUT_SECONDS = 30

FILES = {
    "compose.yaml": "compose.yaml",
    "compose.https.yaml": "compose.https.yaml",
    "Caddyfile": "Caddyfile",
    "scripts/deploy.sh": "deploy.sh",
}


def build_request(root, instance, image, region, revision):
    if not re.fullmatch(r"i-(?:[0-9a-f]{8}|[0-9a-f]{17})", instance):
        raise ValueError("Invalid EC2 instance ID")
    if not re.fullmatch(r"[a-z]{2}(?:-[a-z]+)+-[0-9]+", region):
        raise ValueError("Invalid AWS region")
    if not re.fullmatch(r"[0-9a-f]{40}", revision):
        raise ValueError("Invalid Git revision")
    pattern = (r"[0-9]{12}\.dkr\.ecr\." + re.escape(region)
               + r"\.amazonaws\.com/[a-z0-9][a-z0-9._/-]*@sha256:[0-9a-f]{64}")
    if not re.fullmatch(pattern, image):
        raise ValueError("Invalid ECR image digest")

    buffer = io.BytesIO()
    with tarfile.open(fileobj=buffer, mode="w:gz") as archive:
        for source, target in FILES.items():
            path = root / source
            if path.is_symlink() or not path.is_file():
                raise ValueError("Release input must be a regular file: " + source)
            data = path.read_bytes()
            info = tarfile.TarInfo(target)
            info.size = len(data)
            info.mode = 0o600
            archive.addfile(info, io.BytesIO(data))
    encoded = base64.b64encode(buffer.getvalue()).decode("ascii")
    command = "\n".join([
        "set -eu",
        "umask 077",
        'RELEASE_DIR="$(mktemp -d /opt/nocknock/.release.XXXXXX)"',
        "trap 'rm -rf -- \"$RELEASE_DIR\"' EXIT",
        "printf '%s' " + shlex.quote(encoded)
        + ' | base64 --decode > "$RELEASE_DIR/release.tar.gz"',
        'tar -xzf "$RELEASE_DIR/release.tar.gz" -C "$RELEASE_DIR"',
        'bash "$RELEASE_DIR/deploy.sh" ' + shlex.quote(image) + " "
        + shlex.quote(region) + ' "$RELEASE_DIR"',
    ])
    # 작은 설정 묶음만 보낸다. 커지면 별도 아티팩트 저장소로 전환한다.
    if len(command.encode("utf-8")) > 20000:
        raise ValueError("Release bundle is too large for this deployment path")
    return {
        "DocumentName": "AWS-RunShellScript",
        "InstanceIds": [instance],
        "Comment": "NOCK NOCK deploy " + revision,
        "TimeoutSeconds": 60,
        "Parameters": {"commands": [command], "executionTimeout": [str(SSM_EXECUTION_TIMEOUT_SECONDS)]},
    }


def run_aws(arguments, region):
    try:
        return subprocess.run(
            ["aws", "--region", region, "--no-cli-pager",
             "--cli-connect-timeout", "5", "--cli-read-timeout", "10", *arguments],
            text=True, capture_output=True, check=False, timeout=AWS_CLI_TIMEOUT_SECONDS,
        )
    except subprocess.TimeoutExpired as error:
        raise RuntimeError(
            "AWS CLI timed out; inspect SSM command history before retrying"
        ) from error


def wait_for_command(command_id, instance, region):
    deadline = time.monotonic() + SSM_WAIT_TIMEOUT_SECONDS
    while time.monotonic() < deadline:
        result = run_aws([
            "ssm", "get-command-invocation", "--command-id", command_id,
            "--instance-id", instance, "--output", "json",
        ], region)
        if result.returncode:
            if "InvocationDoesNotExist" in result.stderr:
                time.sleep(5)
                continue
            raise RuntimeError("Cannot read SSM command status: " + command_id)
        status = json.loads(result.stdout)["Status"]
        if status == "Success":
            return
        if status not in {"Pending", "InProgress", "Delayed", "Cancelling"}:
            raise RuntimeError("SSM deployment " + status + "; command ID: " + command_id)
        time.sleep(5)
    raise RuntimeError("SSM wait timed out; inspect command before retrying: " + command_id)


def main():
    if (os.environ.get("GITHUB_REF") != "refs/heads/main"
            or os.environ.get("GITHUB_REPOSITORY") != "final-project-nocknock/BE"):
        raise ValueError("Deployment is only allowed from this repository's main branch")
    root = Path(__file__).resolve().parents[1]
    region = os.environ["AWS_REGION"]
    instance = os.environ["EC2_INSTANCE_ID"]
    request = build_request(root, instance, os.environ["DEPLOY_IMAGE"], region,
                            os.environ["GITHUB_SHA"])
    with tempfile.TemporaryDirectory(prefix="nock-ssm-") as folder:
        path = Path(folder) / "request.json"
        path.write_text(json.dumps(request))
        path.chmod(0o600)
        result = run_aws(["ssm", "send-command", "--cli-input-json", "file://" + str(path),
                          "--output", "json"], region)
    if result.returncode:
        raise RuntimeError("SSM command submission failed; check IAM and managed-node status")
    command_id = json.loads(result.stdout)["Command"]["CommandId"]
    print("SSM command ID:", command_id, flush=True)
    wait_for_command(command_id, instance, region)
    print("Deployment succeeded")


if __name__ == "__main__":
    try:
        main()
    except (KeyError, ValueError, RuntimeError) as error:
        print(str(error), file=sys.stderr)
        sys.exit(1)
