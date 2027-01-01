from pathlib import Path
import unittest

WORKFLOW = Path(__file__).resolve().parents[1] / ".github" / "workflows" / "android.yml"

class AndroidWorkflowContractTest(unittest.TestCase):
    def test_build_workflow_checks_out_code_sets_up_jdk_and_gradle(self):
        text = WORKFLOW.read_text(encoding="utf-8")
        required = ["actions/checkout@", "actions/setup-java@", "gradle/actions/setup-gradle@", "assembleDebug"]
        for item in required:
            with self.subTest(item=item):
                self.assertIn(item, text)

    def test_build_uploads_installable_debug_apk(self):
        text = WORKFLOW.read_text(encoding="utf-8")
        self.assertIn("actions/upload-artifact@", text)
        self.assertIn("app-debug.apk", text)
        self.assertIn("platforms;android-37.0", text)
        self.assertIn("build-tools;37.0.0", text)

    def test_workflow_does_not_expose_release_secrets(self):
        text = WORKFLOW.read_text(encoding="utf-8")
        self.assertNotIn("echo ${{ secrets.", text)
        self.assertIn("permissions:", text)
        self.assertIn("contents: read", text)

if __name__ == "__main__":
    unittest.main()
