"""Package layout invariants shared by the offline and online Android editions."""
from pathlib import Path
import re
import unittest
import xml.etree.ElementTree as ET
from zipfile import ZipFile

ANDROID=Path(__file__).resolve().parents[1]/"android"
JAVA=ANDROID/"src/cn/catrelay/pilot"


class Distribution(unittest.TestCase):
    def test_demo_separation(self):
        manifest=ET.parse(ANDROID/"AndroidManifest.demo.xml")
        self.assertFalse(manifest.findall("uses-permission"))
        self.assertFalse(manifest.findall(".//data"))
        self.assertFalse(manifest.findall(".//meta-data"))
        self.assertRegex((ANDROID.parents[1]/"VERSION").read_text().strip(),r"^\d+\.\d+\.\d+$")
        self.assertNotIn("HttpURLConnection",(ANDROID/"demo/cn/catrelay/pilot/RelayClient.java").read_text("utf8"))

    def test_all_exports_match_inputs(self):
        code=(JAVA/"Screens.java").read_text("utf8")
        files=re.findall(r'a\.export\("([^"]+)"\)',code)
        self.assertEqual(len(files),9)
        self.assertEqual(len(set(files)),7)
        self.assertIn("guide/cat-note-a4.pdf",files)
        activity=(JAVA/"MainActivity.java").read_text("utf8")
        guard=activity.split("void export(String file){",1)[1].split("fileToSave=file;",1)[0]
        self.assertEqual(set(files),set(re.findall(r'"((?:make|guide)/[^"]+)"',guard)))
        for name in set(files):
            path=ANDROID/"assets"/name
            if name.endswith(".pdf"):
                self.assertTrue(path.read_bytes().startswith(b"%PDF-"))
            else:
                with ZipFile(path) as model:
                    self.assertIn("3D/3dmodel.model",model.namelist())
                    self.assertIsNone(model.testzip())
