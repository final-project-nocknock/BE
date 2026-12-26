"""실제 키나 서버 접속 없이 Gemini 전달 및 헬스체크 설정을 검증한다."""

import json
import os
from pathlib import Path
import subprocess
import tempfile
import unittest


ROOT = Path(__file__).resolve().parents[2]


class GeminiComposeTests(unittest.TestCase):

    def render(self, api_key):
        environment = {
            "PATH": os.environ["PATH"],
            "HOME": os.environ.get("HOME", ""),
            "MYSQL_USER": "compose_test",
            "MYSQL_PASSWORD": "test-only-password",
            "MYSQL_ROOT_PASSWORD": "test-only-root-password",
            "API_DOMAIN": "api.example.test",
            "CORS_ALLOWED_ORIGINS": "http://localhost:5173",
        }

        if api_key is not None:
            environment["GEMINI_API_KEY"] = api_key

        with tempfile.TemporaryDirectory(
            prefix="nock-gemini-compose-test-"
        ) as folder:
            env_file = Path(folder) / "empty.env"
            env_file.write_text("")

            return subprocess.run(
                [
                    "docker",
                    "compose",
                    "--project-directory",
                    str(ROOT),
                    "--env-file",
                    str(env_file),
                    "-f",
                    str(ROOT / "compose.yaml"),
                    "-f",
                    str(ROOT / "compose.https.yaml"),
                    "config",
                    "--format",
                    "json",
                ],
                env=environment,
                text=True,
                capture_output=True,
                timeout=30,
            )

    def test_missing_key_is_rejected(self):
        result = self.render(None)

        self.assertNotEqual(result.returncode, 0)
        self.assertIn("GEMINI_API_KEY", result.stderr)

    def test_empty_key_is_rejected(self):
        result = self.render("")

        self.assertNotEqual(result.returncode, 0)
        self.assertIn("GEMINI_API_KEY", result.stderr)

    def test_key_is_passed_only_to_app(self):
        fake_key = "test-only-not-a-real-key"
        result = self.render(fake_key)

        self.assertEqual(result.returncode, 0, result.stderr)

        configuration = json.loads(result.stdout)
        services = configuration["services"]

        self.assertEqual(
            services["app"]["environment"]["GEMINI_API_KEY"],
            fake_key,
        )

        self.assertNotIn(
            "GEMINI_API_KEY",
            services["mysql"].get("environment", {}),
        )

        self.assertNotIn(
            "GEMINI_API_KEY",
            services["caddy"].get("environment", {}),
        )

    def test_app_healthcheck_requires_readiness_200(self):
        result = self.render("test-only-not-a-real-key")

        self.assertEqual(result.returncode, 0, result.stderr)

        configuration = json.loads(result.stdout)
        healthcheck = configuration["services"]["app"]["healthcheck"]
        self.assertEqual(healthcheck["test"][0], "CMD-SHELL")
        # config 출력은 Compose 재사용을 위해 달러를 $$로 이스케이프한다.
        # 컨테이너 셸에 전달되는 형태로 복원한다.
        command = healthcheck["test"][1].replace("$$", "$")

        self.assertIn("/api/v1/health/ready", command)
        self.assertNotIn("/api/v1/users/me", command)

        # Docker가 실행할 셸 명령을 그대로 실행하되 curl만 가짜로 바꾼다.
        # 비교 연산자가 !=로 바뀌거나 test가 제거되는 회귀를 검출한다.
        with tempfile.TemporaryDirectory(prefix="nock-healthcheck-test-") as folder:
            fake_curl = Path(folder) / "curl"
            fake_curl.write_text(
                '#!/bin/sh\n'
                'printf "%s" "$TEST_HTTP_STATUS"\n'
                'exit "$TEST_CURL_EXIT"\n'
            )
            fake_curl.chmod(0o700)

            for http_status, curl_exit, healthy in (
                ("200", "0", True),
                ("401", "0", False),
                ("503", "0", False),
                ("000", "7", False),
            ):
                with self.subTest(status=http_status, curl_exit=curl_exit):
                    check = subprocess.run(
                        ["/bin/sh", "-c", command],
                        env={
                            "PATH": folder + os.pathsep + os.defpath,
                            "TEST_HTTP_STATUS": http_status,
                            "TEST_CURL_EXIT": curl_exit,
                        },
                        text=True,
                        capture_output=True,
                        timeout=10,
                    )
                    self.assertEqual(check.returncode == 0, healthy)


if __name__ == "__main__":
    unittest.main()
