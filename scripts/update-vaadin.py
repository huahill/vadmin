"""Update the root POM from stable Vaadin releases on the current major line."""

import os
from pathlib import Path
import re
import subprocess
from tempfile import TemporaryDirectory
from urllib.request import Request, urlopen
import xml.etree.ElementTree as ET

CENTRAL = "https://repo1.maven.org/maven2/com/vaadin"
STABLE = re.compile(r"[0-9]+\.[0-9]+\.[0-9]+")


def version_key(version):
    if not STABLE.fullmatch(version):
        raise ValueError(f"Expected a stable release, got {version!r}")
    return tuple(map(int, version.split(".")))


def latest_release(current, metadata):
    major = version_key(current)[0]
    candidates = [current]
    for item in metadata.findall("./versioning/versions/version"):
        version = item.text or ""
        if STABLE.fullmatch(version) and version_key(version)[0] == major:
            candidates.append(version)
    return max(candidates, key=version_key)


def managed_flow(pom):
    dependencies = pom.findall("./{*}dependencyManagement/{*}dependencies/{*}dependency")
    versions = [dep.findtext("{*}version") for dep in dependencies
                if dep.findtext("{*}groupId") == "com.vaadin"
                and dep.findtext("{*}artifactId") == "flow-server"
                and dep.findtext("{*}type", "jar") == "jar"
                and dep.find("{*}classifier") is None]
    if len(versions) != 1 or not STABLE.fullmatch(versions[0] or ""):
        raise ValueError(f"Expected one stable managed com.vaadin:flow-server, got {versions}")
    return versions[0]


def resolve_flow(vaadin):
    with TemporaryDirectory() as directory:
        output = Path(directory) / "effective-pom.xml"
        subprocess.run([
            "./mvnw", "-N", "-B", "-ntp", f"-Dvaadin.version={vaadin}",
            "org.apache.maven.plugins:maven-help-plugin:3.5.1:effective-pom",
            f"-Doutput={output}",
        ], check=True)
        return managed_flow(ET.parse(output))


def check_plugin(flow):
    # A partial Central release should fail before any edit. The next run retries.
    url = f"{CENTRAL}/flow-maven-plugin/{flow}/flow-maven-plugin-{flow}.jar"
    with urlopen(Request(url, method="HEAD"), timeout=30):
        pass


def update(pom, metadata):
    original = pom.read_text(encoding="utf-8")
    props = ET.fromstring(original).find("{*}properties")
    current = props.findtext("{*}vaadin.version")
    candidate = latest_release(current, metadata)
    if candidate == current:
        print(f"No newer Vaadin BOM on the current major line ({current}).")
        return

    flow = resolve_flow(candidate)
    check_plugin(flow)
    updated = original
    for name, value in [("vaadin.version", candidate), ("flow-maven-plugin.version", flow)]:
        previous = props.findtext("{*}" + name)
        before = f"<{name}>{previous}</{name}>"
        if updated.count(before) != 1:
            raise ValueError(f"Expected one literal {name} property")
        updated = updated.replace(before, f"<{name}>{value}</{name}>")
    pom.write_text(updated, encoding="utf-8")
    print(f"Vaadin {current} -> {candidate}, managed Flow {flow}")
    if "GITHUB_OUTPUT" in os.environ:
        with open(os.environ["GITHUB_OUTPUT"], "a", encoding="utf-8") as output:
            print(f"vaadin={candidate}\nflow={flow}", file=output)


if __name__ == "__main__":
    with urlopen(f"{CENTRAL}/vaadin-bom/maven-metadata.xml", timeout=30) as response:
        metadata = ET.parse(response)
    update(Path("pom.xml"), metadata)
