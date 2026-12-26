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
        command = " ".join(healthcheck["test"])

        self.assertIn("/api/v1/health/ready", command)
        self.assertIn('"200"', command)
        self.assertNotIn("/api/v1/users/me", command)


if __name__ == "__main__":
    unittest.main()