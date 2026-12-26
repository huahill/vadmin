"""Offline checks for the Vaadin update policy."""

from importlib import import_module
import os
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import patch
import xml.etree.ElementTree as ET

updater = import_module("update-vaadin")


def metadata(*versions):
    items = "".join(f"<version>{v}</version>" for v in versions)
    return ET.fromstring(f"<metadata><versioning><versions>{items}</versions></versioning></metadata>")


class VaadinUpdateTest(unittest.TestCase):
    def setUp(self):
        temp = TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.pom = Path(temp.name) / "pom.xml"
        self.original = """<project xmlns="http://maven.apache.org/POM/4.1.0">
  <properties>
    <vaadin.version>25.3.9</vaadin.version>
    <flow-maven-plugin.version>25.3.10</flow-maven-plugin.version>
  </properties>
</project>"""
        self.pom.write_text(self.original)
        self.output = Path(temp.name) / "output"
        self.enterContext(patch.dict(os.environ, GITHUB_OUTPUT=str(self.output)))
        self.check = self.enterContext(patch.object(updater, "check_plugin"))
        self.resolve = self.enterContext(patch.object(updater, "resolve_flow", return_value="25.3.11"))

    def test_plugin_only_new_major_and_prereleases_do_not_trigger_an_update(self):
        updater.update(self.pom, metadata("25.3.8", "25.3.9", "25.4.0-rc1", "26.0.0"))
        self.resolve.assert_not_called()
        self.check.assert_not_called()
        self.assertFalse(self.output.exists())
        self.assertEqual(self.original, self.pom.read_text())

    def test_numeric_order_independent_flow_patch_and_idempotence(self):
        releases = metadata("25.3.10", "25.3.9")
        updater.update(self.pom, releases)
        updater.update(self.pom, releases)
        self.resolve.assert_called_once_with("25.3.10")
        self.check.assert_called_once_with("25.3.11")
        self.assertIn("<vaadin.version>25.3.10</vaadin.version>", self.pom.read_text())
        self.assertIn("<flow-maven-plugin.version>25.3.11</flow-maven-plugin.version>", self.pom.read_text())
        self.assertEqual("vaadin=25.3.10\nflow=25.3.11\n", self.output.read_text())

    def test_incomplete_release_leaves_pom_untouched(self):
        self.check.side_effect = OSError("plugin not published yet")
        with self.assertRaises(OSError):
            updater.update(self.pom, metadata("25.3.10"))
        self.assertEqual(self.original, self.pom.read_text())
        self.assertFalse(self.output.exists())

    def test_only_concrete_managed_server_is_accepted(self):
        dependency = """<dependency><groupId>com.vaadin</groupId>
            <artifactId>flow-server</artifactId><version>25.3.11</version></dependency>"""

        def effective(entries):
            return ET.fromstring(f"""<project xmlns="http://maven.apache.org/POM/4.1.0">
                <dependencies>{dependency}</dependencies>
                <dependencyManagement><dependencies>{entries}</dependencies></dependencyManagement>
                </project>""")

        self.assertEqual("25.3.11", updater.managed_flow(effective(dependency)))
        for invalid in ("", dependency * 2, dependency.replace("25.3.11", "${flow.version}")):
            with self.assertRaises(ValueError):
                updater.managed_flow(effective(invalid))


if __name__ == "__main__":
    unittest.main()
