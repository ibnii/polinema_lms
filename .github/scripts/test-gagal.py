"""Tulis test yang gagal sebagai anotasi GitHub, supaya terbaca tanpa membuka log lengkap."""
import glob
import xml.etree.ElementTree as ET

for path in sorted(glob.glob("app/build/test-results/testDebugUnitTest/*.xml")):
    for case in ET.parse(path).getroot().iter("testcase"):
        for problem in [*case.findall("failure"), *case.findall("error")]:
            name = f"{case.get('classname', '').rsplit('.', 1)[-1]}.{case.get('name')}"
            detail = "\n".join((problem.text or problem.get("message") or "").splitlines()[:25])
            escaped = detail.replace("%", "%25").replace("\r", "%0D").replace("\n", "%0A")
            print(f"::error title=Test gagal: {name}::{escaped}")
