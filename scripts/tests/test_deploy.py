import base64
import importlib.util
import io
import json
import os
from pathlib import Path
import subprocess
import sys
import tarfile
import tempfile
import unittest
from unittest import mock

ROOT = Path(__file__).resolve().parents[2]
SPEC = importlib.util.spec_from_file_location("deploy_via_ssm", ROOT / "scripts/deploy_via_ssm.py")
SSM = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(SSM)
IMAGE = "123456789012.dkr.ecr.ap-northeast-2.amazonaws.com/nocknock-be@sha256:" + "a" * 64
OLD_IMAGE = "nocknock-backend:78fbc0a"
INSTANCE = "i-0123456789abcdef0"
REVISION = "b" * 40

FAKE_PROGRAM = r'''#!/usr/bin/env python3
import json
import os
from pathlib import Path
import sys
import subprocess

name = Path(sys.argv[0]).name
args = sys.argv[1:]
with open(os.environ['FAKE_LOG'], 'a') as log:
    log.write(json.dumps([name, args, os.environ.get('APP_IMAGE', '')]) + '\n')
new = os.environ.get('APP_IMAGE', '').startswith('123456789012.dkr.ecr.')
state_path = Path(os.environ['FAKE_STATE'])
old_app_id = 'sha256:' + '1' * 64
new_app_id = 'sha256:' + '2' * 64
old_caddy_id = 'sha256:' + '3' * 64
new_caddy_id = 'sha256:' + '4' * 64
old_caddy_ref = os.environ.get('FAKE_OLD_CADDY_REF', 'caddy:2.11.9-alpine')
new_caddy_ref = os.environ.get('FAKE_CANDIDATE_CADDY_REF', old_caddy_ref)
if state_path.exists():
    state = json.loads(state_path.read_text())
else:
    state = {
        'images': {os.environ['OLD_IMAGE']: old_app_id, old_caddy_ref: old_caddy_id,
                   old_app_id: old_app_id, old_caddy_id: old_caddy_id},
        'app': {'reference': os.environ['OLD_IMAGE'], 'image_id': old_app_id,
                'running': not bool(os.environ.get('STOPPED_APP'))},
        'caddy': {'reference': old_caddy_ref, 'image_id': old_caddy_id, 'running': True},
        'marker_seen_on_up': [],
    }

def save():
    state_path.write_text(json.dumps(state))

if name == 'timeout':
    command = args[3:]
    if os.environ.get('FAIL_PREPARATION_TIMEOUT') and command[:2] == ['docker', 'pull']:
        sys.exit(124)
    if os.environ.get('FAIL_NEW_UP_TIMEOUT') and new and 'up' in command:
        sys.exit(124)
    sys.exit(subprocess.run(command).returncode)
elif name == 'flock':
    if os.environ.get('FAIL_LOCK'):
        sys.exit(1)
elif name == 'aws':
    if os.environ.get('FAIL_LOGIN'):
        sys.exit(31)
    print('synthetic-login-value')
elif name == 'docker':
    if args[:1] == ['login']:
        sys.stdin.read()
    elif args[:1] == ['inspect']:
        service = 'caddy' if args[-1] == 'existing-caddy-container' else 'app'
        field = args[args.index('--format') + 1]
        current = state[service]
        if field == '{{.Config.Image}}':
            print(current['reference'])
        elif field == '{{.Image}}':
            print(current['image_id'])
        elif field == '{{.State.Running}}':
            print('true' if current['running'] else 'false')
        else:
            sys.exit(45)
    elif args[:2] == ['image', 'inspect']:
        if args[-1] not in state['images']:
            sys.exit(46)
    elif args[:2] == ['image', 'tag']:
        source, target = args[-2:]
        if source.startswith('nocknock-caddy-recovery:') and os.environ.get('FAIL_CADDY_RETAG'):
            sys.exit(47)
        if source not in state['images']:
            sys.exit(48)
        state['images'][target] = state['images'][source]
        save()
    elif args[:2] == ['image', 'rm']:
        state['images'].pop(args[-1], None)
        save()
    elif args[:1] == ['pull']:
        state['images'][args[-1]] = new_app_id
        state['images'][new_app_id] = new_app_id
        save()
    elif args[:1] == ['compose']:
        if 'ps' in args:
            service = args[-1]
            missing = service == 'app' and os.environ.get('MISSING_APP')
            if not missing and (state[service]['running'] or '-a' in args):
                print('existing-' + service + '-container')
        if 'config' in args and '--format' in args:
            candidate = any('/release/' in item for item in args)
            key = 'FAKE_CANDIDATE_DOMAIN' if candidate else 'FAKE_OLD_DOMAIN'
            domain = os.environ.get(key, 'nock-nock.duckdns.org')
            print(json.dumps({'services': {'caddy': {'environment': {'API_DOMAIN': domain}}},
                              'private_test_value': 'must-not-appear-in-output'}))
        if 'pull' in args and args[-1] == 'caddy':
            if os.environ.get('FAIL_CADDY_PULL'):
                sys.exit(124)
            if '@sha256:' not in new_caddy_ref or new_caddy_ref not in state['images']:
                state['images'][new_caddy_ref] = new_caddy_id
                state['images'][new_caddy_id] = new_caddy_id
            save()
        if 'validate' in args and os.environ.get('FAIL_VALIDATION'):
            sys.exit(32)
        if 'up' in args:
            marker = Path(os.environ['DEPLOY_DIR']) / '.deployment-recovery-required'
            state['marker_seen_on_up'].append(marker.exists())
            save()
            if os.environ.get('FAIL_ALL_UP'):
                sys.exit(33)
            if new and os.environ.get('FAIL_NEW_UP'):
                sys.exit(34)
            service = args[-1]
            reference = os.environ.get('APP_IMAGE', os.environ['OLD_IMAGE']) if service == 'app' else (new_caddy_ref if new else old_caddy_ref)
            image_id = state['images'][reference]
            if service == 'caddy' and not new and os.environ.get('WRONG_RESTORED_CADDY_ID'):
                image_id = new_caddy_id
            state[service] = {'reference': reference, 'image_id': image_id, 'running': True}
            save()
elif name == 'curl':
    local = '--resolve' in args
    failure = (os.environ.get('FAIL_HEALTH')
               or (local and os.environ.get('FAIL_LOCAL_HEALTH'))
               or (not local and os.environ.get('FAIL_PUBLIC_HEALTH')))
    if new and local and os.environ.get('FAIL_LOCAL_TLS'):
        sys.exit(60)
    print('503' if new and failure else '401', end='')
'''


class DeploymentTests(unittest.TestCase):
    def setUp(self):
        self.temporary = tempfile.TemporaryDirectory(prefix="nock-deploy-test-")
        self.addCleanup(self.temporary.cleanup)
        self.folder = Path(self.temporary.name)
        self.base = self.folder / "server"
        self.release = self.folder / "release"
        self.bin = self.folder / "bin"
        for folder in (self.base, self.release, self.bin):
            folder.mkdir()
        self.secret = "test-only-private-value-$-!"
        (self.base / ".env").write_text(
            "API_DOMAIN=nock-nock.duckdns.org\nMYSQL_PASSWORD='" + self.secret
            + "'\nAPP_IMAGE=" + OLD_IMAGE + "\n")
        (self.base / ".env").chmod(0o600)
        for name in ("compose.yaml", "compose.https.yaml", "Caddyfile"):
            (self.base / name).write_text("old-" + name + "\n")
            (self.release / name).write_text("new-" + name + "\n")
        for name in ("aws", "docker", "curl", "flock", "timeout"):
            path = self.bin / name
            path.write_text(FAKE_PROGRAM)
            path.chmod(0o755)
        self.environment = dict(os.environ,
            PATH=str(self.bin) + os.pathsep + os.environ["PATH"],
            DEPLOY_DIR=str(self.base), FAKE_LOG=str(self.folder / "calls.jsonl"),
            FAKE_STATE=str(self.folder / "docker-state.json"),
            OLD_IMAGE=OLD_IMAGE, DEPLOY_HEALTH_ATTEMPTS="1", DEPLOY_HEALTH_INTERVAL="0")
        self.environment.pop("APP_IMAGE", None)

    def execute(self, **flags):
        result = subprocess.run(
            ["bash", str(ROOT / "scripts/deploy.sh"), IMAGE, "ap-northeast-2", str(self.release)],
            env=dict(self.environment, **flags), text=True, capture_output=True, timeout=30)
        self.assertNotIn(self.secret, result.stdout + result.stderr)
        self.assertNotIn("must-not-appear-in-output", result.stdout + result.stderr)
        marker = self.base / ".deployment-recovery-required"
        if not (marker.exists() or marker.is_symlink()) and not flags.get("LEGACY_BACKUP"):
            self.assertFalse(list(self.base.glob(".rollback.*")))
        self.assertFalse(list(self.base.glob(".docker-login.*")))
        self.assertFalse(list(self.base.glob(".env-deploy-*")))
        return result

    def assert_old_configuration(self):
        self.assertIn("APP_IMAGE=" + OLD_IMAGE, (self.base / ".env").read_text())
        self.assertIn(self.secret, (self.base / ".env").read_text())
        for name in ("compose.yaml", "compose.https.yaml", "Caddyfile"):
            self.assertEqual((self.base / name).read_text(), "old-" + name + "\n")

    def test_success_preserves_secret_and_updates_digest(self):
        result = self.execute()
        self.assertEqual(result.returncode, 0, result.stderr)
        text = (self.base / ".env").read_text()
        self.assertIn(self.secret, text)
        self.assertIn("APP_IMAGE=" + IMAGE, text)
        self.assertEqual((self.base / ".env").stat().st_mode & 0o777, 0o600)
        for name in ("compose.yaml", "compose.https.yaml", "Caddyfile"):
            self.assertEqual((self.base / name).read_text(), "new-" + name + "\n")
        calls = [json.loads(line) for line in (self.folder / "calls.jsonl").read_text().splitlines()]
        for name, args, _ in calls:
            self.assertNotIn("down", args)
            self.assertNotIn("prune", args)
            if name == "docker" and "up" in args:
                self.assertNotIn("mysql", args)
        self.assertIn("Deployment succeeded", result.stdout)

    def test_new_app_failure_rolls_back_and_still_fails(self):
        result = self.execute(FAIL_NEW_UP="1")
        self.assertNotEqual(result.returncode, 0)
        self.assert_old_configuration()
        self.assertIn("Rollback succeeded", result.stderr)

    def test_https_failure_rolls_back(self):
        result = self.execute(FAIL_HEALTH="1")
        self.assertNotEqual(result.returncode, 0)
        self.assert_old_configuration()
        self.assertIn("Rollback succeeded", result.stderr)

    def test_validation_failure_does_not_change_server(self):
        result = self.execute(FAIL_VALIDATION="1")
        self.assertNotEqual(result.returncode, 0)
        self.assert_old_configuration()
        self.assertNotIn("Restoring previous", result.stderr)

    def test_login_failure_does_not_change_server(self):
        result = self.execute(FAIL_LOGIN="1")
        self.assertNotEqual(result.returncode, 0)
        self.assert_old_configuration()

    def test_rollback_failure_is_reported(self):
        result = self.execute(FAIL_ALL_UP="1")
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("ROLLBACK FAILED", result.stderr)
        self.assertNotIn("Rollback succeeded", result.stderr)


    def calls(self):
        return [json.loads(line) for line in (self.folder / "calls.jsonl").read_text().splitlines()]

    def test_configured_domain_checks_local_and_public_https(self):
        domain = "api.staging.example.test"
        result = self.execute(FAKE_CANDIDATE_DOMAIN=domain)
        self.assertEqual(result.returncode, 0, result.stderr)
        calls = [args for name, args, _ in self.calls() if name == "curl"]
        self.assertEqual(len(calls), 2)
        for args in calls:
            self.assertEqual(args[-1], "https://" + domain + "/api/v1/users/me")
            self.assertNotIn("--insecure", args)
            self.assertNotIn("-k", args)
            self.assertIn("--noproxy", args)
        self.assertIn(domain + ":443:127.0.0.1", calls[0])
        self.assertNotIn("--resolve", calls[1])

    def test_rollback_checks_previous_domain(self):
        result = self.execute(FAIL_NEW_UP="1", FAKE_OLD_DOMAIN="old.example.test",
                              FAKE_CANDIDATE_DOMAIN="new.example.test")
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("Rollback succeeded", result.stderr)
        calls = [args for name, args, _ in self.calls() if name == "curl"]
        self.assertTrue(calls)
        for args in calls:
            self.assertEqual(args[-1], "https://old.example.test/api/v1/users/me")

    def test_local_https_failure_is_not_hidden_by_public_success(self):
        result = self.execute(FAIL_LOCAL_HEALTH="1")
        self.assertNotEqual(result.returncode, 0)
        self.assert_old_configuration()
        self.assertIn("Rollback succeeded", result.stderr)

    def test_public_https_failure_is_not_hidden_by_local_success(self):
        result = self.execute(FAIL_PUBLIC_HEALTH="1")
        self.assertNotEqual(result.returncode, 0)
        self.assert_old_configuration()
        self.assertIn("Rollback succeeded", result.stderr)

    def test_local_certificate_failure_rolls_back(self):
        result = self.execute(FAIL_LOCAL_TLS="1")
        self.assertNotEqual(result.returncode, 0)
        self.assert_old_configuration()
        self.assertIn("Rollback succeeded", result.stderr)

    def test_invalid_domain_does_not_change_server(self):
        result = self.execute(FAKE_CANDIDATE_DOMAIN="https://wrong.example.test/path")
        self.assertNotEqual(result.returncode, 0)
        self.assert_old_configuration()
        self.assertFalse(any(name == "aws" for name, _, _ in self.calls()))

    def test_lock_timeout_stops_before_preparation(self):
        result = self.execute(FAIL_LOCK="1")
        self.assertNotEqual(result.returncode, 0)
        self.assert_old_configuration()
        self.assertFalse(any(name == "aws" for name, _, _ in self.calls()))

    def test_preparation_timeout_does_not_change_server(self):
        result = self.execute(FAIL_PREPARATION_TIMEOUT="1")
        self.assertNotEqual(result.returncode, 0)
        self.assert_old_configuration()
        self.assertNotIn("Restoring previous", result.stderr)

    def test_apply_timeout_attempts_rollback_and_still_fails(self):
        result = self.execute(FAIL_NEW_UP_TIMEOUT="1")
        self.assertNotEqual(result.returncode, 0)
        self.assert_old_configuration()
        self.assertIn("Rollback succeeded", result.stderr)

    def test_external_commands_have_time_limits(self):
        result = self.execute()
        self.assertEqual(result.returncode, 0, result.stderr)
        calls = self.calls()
        wrappers = [args for name, args, _ in calls if name == "timeout"]
        self.assertTrue(any(args[2] == "210" and "up" in args and args[-1] == "app"
                            for args in wrappers))
        self.assertTrue(any(args[2] == "90" and "up" in args and args[-1] == "caddy"
                            for args in wrappers))
        self.assertTrue(any(args[2] == "300" and args[3:5] == ["docker", "pull"]
                            for args in wrappers))
        self.assertTrue(any(name == "flock" and args == ["-w", "60", "9"]
                            for name, args, _ in calls))


    def state(self):
        return json.loads((self.folder / "docker-state.json").read_text())

    def test_stopped_app_can_be_found_and_deployed(self):
        result = self.execute(STOPPED_APP="1")
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertTrue(self.state()["app"]["running"])
        calls = [args for name, args, _ in self.calls() if name == "docker" and "ps" in args]
        self.assertTrue(any(args[-1] == "app" and "-a" in args for args in calls))

    def test_missing_app_stops_before_image_pull(self):
        result = self.execute(MISSING_APP="1")
        self.assertNotEqual(result.returncode, 0)
        self.assert_old_configuration()
        self.assertFalse(any(name == "aws" for name, _, _ in self.calls()))

    def test_caddy_image_is_pinned_before_pull_and_restored_by_id(self):
        result = self.execute(FAIL_HEALTH="1")
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("Rollback succeeded", result.stderr)
        state = self.state()
        self.assertEqual(state["caddy"]["image_id"], "sha256:" + "3" * 64)
        self.assertEqual(state["images"]["caddy:2.11.9-alpine"], "sha256:" + "3" * 64)
        calls = self.calls()
        pin = next(i for i, (name, args, _) in enumerate(calls)
                   if name == "docker" and args[:2] == ["image", "tag"]
                   and args[-1].startswith("nocknock-caddy-recovery:"))
        pull = next(i for i, (name, args, _) in enumerate(calls)
                    if name == "docker" and "compose" in args and "pull" in args)
        self.assertLess(pin, pull)

    def test_marker_exists_before_apply_and_is_removed_on_success(self):
        result = self.execute()
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertFalse((self.base / ".deployment-recovery-required").exists())
        self.assertTrue(self.state()["marker_seen_on_up"])
        self.assertTrue(all(self.state()["marker_seen_on_up"]))
        self.assertFalse(any(ref.startswith("nocknock-caddy-recovery:")
                             for ref in self.state()["images"]))

    def test_failed_rollback_retains_marker_and_caddy_image(self):
        result = self.execute(FAIL_ALL_UP="1")
        self.assertNotEqual(result.returncode, 0)
        marker = self.base / ".deployment-recovery-required"
        self.assertEqual(marker.stat().st_mode & 0o777, 0o600)
        text = marker.read_text()
        self.assertNotIn(self.secret, text)
        data = json.loads(text)
        self.assertTrue(Path(data["backup_directory"]).is_dir())
        self.assertEqual(self.state()["images"][data["caddy_recovery_reference"]],
                         "sha256:" + "3" * 64)

    def test_next_deployment_is_blocked_after_failed_rollback(self):
        first = self.execute(FAIL_ALL_UP="1")
        self.assertNotEqual(first.returncode, 0)
        marker = self.base / ".deployment-recovery-required"
        original = marker.read_bytes()
        before = len(self.calls())
        second = self.execute()
        self.assertEqual(second.returncode, 3)
        self.assertIn("RECOVERY REQUIRED", second.stderr)
        self.assertEqual(marker.read_bytes(), original)
        for name, _, _ in self.calls()[before:]:
            self.assertNotIn(name, ("aws", "docker"))

    def test_old_recovery_directory_also_blocks_deployment(self):
        directory = self.base / ".rollback.legacy"
        directory.mkdir()
        (directory / "evidence").write_text("keep")
        result = self.execute(LEGACY_BACKUP="1")
        self.assertEqual(result.returncode, 3)
        self.assertEqual((directory / "evidence").read_text(), "keep")
        self.assertFalse(any(name in ("aws", "docker") for name, _, _ in self.calls()))

    def test_marker_symlink_blocks_deployment_without_following_it(self):
        target = self.folder / "evidence"
        target.write_text("keep")
        (self.base / ".deployment-recovery-required").symlink_to(target)
        result = self.execute()
        self.assertEqual(result.returncode, 3)
        self.assertEqual(target.read_text(), "keep")

    def test_wrong_restored_caddy_id_is_not_reported_as_success(self):
        result = self.execute(FAIL_HEALTH="1", WRONG_RESTORED_CADDY_ID="1")
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("ROLLBACK FAILED", result.stderr)
        self.assertNotIn("Rollback succeeded", result.stderr)
        self.assertTrue((self.base / ".deployment-recovery-required").exists())

    def test_caddy_retag_failure_keeps_recovery_block(self):
        result = self.execute(FAIL_NEW_UP="1", FAIL_CADDY_RETAG="1")
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("ROLLBACK FAILED", result.stderr)
        self.assertTrue((self.base / ".deployment-recovery-required").exists())

    def test_digest_reference_is_not_used_as_tag_target(self):
        reference = "caddy@sha256:" + "c" * 64
        result = self.execute(FAIL_NEW_UP="1", FAKE_OLD_CADDY_REF=reference)
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("Rollback succeeded", result.stderr)
        for name, args, _ in self.calls():
            if name == "docker" and args[:2] == ["image", "tag"]:
                self.assertNotEqual(args[-1], reference)


    def test_validation_failure_restores_caddy_cached_tag(self):
        result = self.execute(FAIL_VALIDATION="1")
        self.assertNotEqual(result.returncode, 0)
        self.assert_old_configuration()
        state = self.state()
        self.assertEqual(state["images"]["caddy:2.11.9-alpine"], "sha256:" + "3" * 64)
        self.assertFalse((self.base / ".deployment-recovery-required").exists())
        self.assertFalse(any(ref.startswith("nocknock-caddy-recovery:")
                             for ref in state["images"]))

    def test_preparation_cache_restore_failure_preserves_recovery_block(self):
        result = self.execute(FAIL_VALIDATION="1", FAIL_CADDY_RETAG="1")
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("RECOVERY REQUIRED", result.stderr)
        self.assertTrue((self.base / ".deployment-recovery-required").exists())
        self.assertEqual(len(list(self.base.glob(".rollback.*"))), 1)

    def test_incomplete_caddy_pull_requires_manual_check_before_retry(self):
        result = self.execute(FAIL_CADDY_PULL="1")
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("RECOVERY REQUIRED", result.stderr)
        self.assert_old_configuration()
        self.assertTrue((self.base / ".deployment-recovery-required").exists())
        before = len(self.calls())
        second = self.execute()
        self.assertEqual(second.returncode, 3)
        self.assertFalse(any(name in ("aws", "docker")
                             for name, _, _ in self.calls()[before:]))


class PayloadTests(unittest.TestCase):
    def setUp(self):
        self.temporary = tempfile.TemporaryDirectory(prefix="nock-payload-test-")
        self.addCleanup(self.temporary.cleanup)
        self.root = Path(self.temporary.name)
        for source in SSM.FILES:
            path = self.root / source
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text("safe deployment input\n")
        (self.root / ".env").write_text("MYSQL_PASSWORD=must-not-be-sent\n")
        (self.root / "01_erdcloud_import.sql").write_text("must-not-run\n")

    def request(self, **changes):
        values = dict(instance=INSTANCE, image=IMAGE, region="ap-northeast-2", revision=REVISION)
        values.update(changes)
        return SSM.build_request(self.root, **values)

    def test_bundle_contains_only_allowed_files(self):
        request = self.request()
        command = request["Parameters"]["commands"][0]
        import shlex
        encoded_line = next(line for line in command.splitlines() if line.startswith("printf "))
        encoded = shlex.split(encoded_line)[2]
        with tarfile.open(fileobj=io.BytesIO(base64.b64decode(encoded)), mode="r:gz") as archive:
            self.assertEqual(set(archive.getnames()), set(SSM.FILES.values()))
            self.assertNotIn("must-not-be-sent", b"".join(archive.extractfile(item).read() for item in archive).decode())
        self.assertEqual(request["InstanceIds"], [INSTANCE])
        self.assertEqual(request["Parameters"]["executionTimeout"], ["2400"])

    def test_invalid_inputs_are_rejected(self):
        for changes in ({"instance":"i-bad;echo x"}, {"image":"image:latest"},
                        {"region":"us-east-1"}, {"revision":"main;echo x"}):
            with self.subTest(changes=changes), self.assertRaises(ValueError):
                self.request(**changes)

    def test_symlink_input_is_rejected(self):
        path = self.root / "Caddyfile"
        path.unlink()
        path.symlink_to(self.root / ".env")
        with self.assertRaises(ValueError):
            self.request()

    def test_oversized_bundle_is_rejected(self):
        (self.root / "Caddyfile").write_bytes(os.urandom(25000))
        with self.assertRaises(ValueError):
            self.request()

    def test_non_main_branch_cannot_submit_a_command(self):
        with mock.patch.dict(os.environ, {"GITHUB_REF":"refs/heads/deploy/aws-github-actions",
                                         "GITHUB_REPOSITORY":"final-project-nocknock/BE"}), \
             mock.patch.object(SSM, "run_aws") as run:
            with self.assertRaises(ValueError):
                SSM.main()
            run.assert_not_called()

    def test_ssm_wait_retries_eventual_consistency(self):
        results = [subprocess.CompletedProcess([], 1, "", "InvocationDoesNotExist"),
                   subprocess.CompletedProcess([], 0, '{"Status":"InProgress"}', ""),
                   subprocess.CompletedProcess([], 0, '{"Status":"Success"}', "")]
        with mock.patch.object(SSM, "run_aws", side_effect=results), mock.patch.object(SSM.time, "sleep"):
            SSM.wait_for_command("command-id", INSTANCE, "ap-northeast-2")

    def test_failed_ssm_command_is_not_success(self):
        result = subprocess.CompletedProcess([], 0, '{"Status":"Failed"}', "")
        with mock.patch.object(SSM, "run_aws", return_value=result), self.assertRaises(RuntimeError):
            SSM.wait_for_command("command-id", INSTANCE, "ap-northeast-2")


    def test_ssm_wait_budget_exceeds_execution_and_delivery(self):
        request = self.request()
        execution = int(request["Parameters"]["executionTimeout"][0])
        self.assertGreater(SSM.SSM_WAIT_TIMEOUT_SECONDS,
                           execution + request["TimeoutSeconds"])

    def test_ssm_wait_expiry_does_not_resubmit(self):
        with mock.patch.object(SSM.time, "monotonic", side_effect=[0, SSM.SSM_WAIT_TIMEOUT_SECONDS + 1]), \
             mock.patch.object(SSM, "run_aws") as run:
            with self.assertRaisesRegex(RuntimeError, "SSM wait timed out"):
                SSM.wait_for_command("command-id", INSTANCE, "ap-northeast-2")
            run.assert_not_called()

    def test_aws_cli_timeout_is_reported(self):
        with mock.patch.object(SSM.subprocess, "run",
                               side_effect=subprocess.TimeoutExpired("aws", 30)) as run:
            with self.assertRaisesRegex(RuntimeError, "inspect SSM command history"):
                SSM.run_aws(["ssm", "get-command-invocation"], "ap-northeast-2")
            self.assertEqual(run.call_args.kwargs["timeout"], 30)


if __name__ == "__main__":
    unittest.main()
