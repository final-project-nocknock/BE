"""컨테이너를 실행하지 않고 Compose의 CORS 설정 계약을 검증한다."""

import json
import os
from pathlib import Path
import subprocess
import tempfile
import unittest


ROOT = Path(__file__).resolve().parents[2]


class ComposeCorsTests(unittest.TestCase):
    def render(self, origin):
        # 실제 프로젝트 .env와 셸의 배포 변수를 사용하지 않는다.
        environment = {
            "PATH": os.environ["PATH"],
            "HOME": os.environ.get("HOME", ""),
            "MYSQL_USER": "compose_test",
            "MYSQL_PASSWORD": "test-only-password",
            "MYSQL_ROOT_PASSWORD": "test-only-root-password",
            "API_DOMAIN": "api.example.test",
            "GEMINI_API_KEY": "test-only-not-a-real-key",
        }

        if origin is not None:
            environment["CORS_ALLOWED_ORIGINS"] = origin
        with tempfile.TemporaryDirectory(prefix="nock-compose-test-") as folder:
            env_file = Path(folder) / "empty.env"
            env_file.write_text("")
            return subprocess.run(
                ["docker", "compose", "--project-directory", str(ROOT),
                 "--env-file", str(env_file), "-f", str(ROOT / "compose.yaml"),
                 "-f", str(ROOT / "compose.https.yaml"), "config", "--format", "json"],
                env=environment, text=True, capture_output=True, timeout=30,
            )

    def test_missing_cors_origin_is_rejected(self):
        result = self.render(None)
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("CORS_ALLOWED_ORIGINS", result.stderr)

    def test_empty_cors_origin_is_rejected(self):
        result = self.render("")
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("CORS_ALLOWED_ORIGINS", result.stderr)

    def test_explicit_origins_are_passed_to_app(self):
        for origin in ("http://localhost:5173",
                       "http://localhost:5173,https://web.example.test"):
            with self.subTest(origin=origin):
                result = self.render(origin)
                self.assertEqual(result.returncode, 0, result.stderr)
                configuration = json.loads(result.stdout)
                self.assertEqual(
                    configuration["services"]["app"]["environment"]["CORS_ALLOWED_ORIGINS"],
                    origin,
                )


if __name__ == "__main__":
    unittest.main()
