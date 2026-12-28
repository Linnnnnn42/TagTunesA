#!/usr/bin/env python3
"""Packs the JavaScript libraries that plugins can require into the app's assets.

    python tools/plugin_libs.py fetch <scratch dir>   # download and check the packages
    python tools/plugin_libs.py pack <scratch dir>    # write app/src/main/assets/plugins/lib

The packages, their versions and npm's integrity hashes are pinned in tools/plugin_libs.lock.json.
`fetch` downloads those from registry.npmjs.org, and only takes what has the pinned hash. `pack`
follows the `require`s from each library's main file and writes the modules that are reached, one
file per package, unchanged but for being wrapped in a call of define(); see assets/plugins/plugin.js
for how they are loaded. Nothing of the packages is ever run, and neither Node nor npm is needed.
The files written are committed, so that a build needs none of this.

To take a new version: change it in the lock file with the hash npm shows for it (dist.integrity in
https://registry.npmjs.org/<name>/<version>), its dependencies likewise, then run both steps and the
unit tests (PluginLibrariesTest), and check the licences.
"""
from __future__ import annotations

import base64
import hashlib
import json
import posixpath
import re
import sys
import tarfile
import time
import urllib.request
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
LOCK = Path(__file__).with_name("plugin_libs.lock.json")
OUT = ROOT / "app/src/main/assets/plugins/lib"
REGISTRY = "https://registry.npmjs.org/"
MAX_PACKAGE = 20 << 20
ATTEMPTS = 4

# A require() of a name in quotes, outside of comments as far as the libraries here go.
REQUIRE = re.compile(r"""(?<![\w.$])require\(\s*(["'])([^"'\n]+)\1\s*\)""")
COMMENT = re.compile(r"/\*.*?\*/|(?<![:\"'\\\w])//[^\n]*", re.S)
LICENSE_NAMES = re.compile(r"^(licen[sc]e|copying|notice)", re.I)


def locked() -> dict[str, dict]:
    """The packages by their place in the tree: "parse5", "parse5/entities" for one below another."""
    return json.loads(LOCK.read_text(encoding="utf-8"))["packages"]


def file_of(place: str, package: dict) -> str:
    return f"{name_of(place)}-{package['version']}.tgz"


def name_of(place: str) -> str:
    return place.rsplit("/", 1)[-1]


def checked(data: bytes, integrity: str, what: str) -> bytes:
    algorithm, _, expected = integrity.partition("-")
    if algorithm != "sha512":
        raise SystemExit(f"{what}: not a sha512 hash: {integrity}")
    if base64.b64encode(hashlib.sha512(data).digest()).decode() != expected:
        raise SystemExit(f"{what}: the hash differs from the pinned one")
    return data


def download(url: str) -> bytes:
    for attempt in range(ATTEMPTS):
        try:
            with urllib.request.urlopen(url, timeout=30) as response:
                return response.read(MAX_PACKAGE + 1)
        except OSError as e:
            if attempt == ATTEMPTS - 1:
                raise SystemExit(f"{url}: {e}")
            time.sleep(1 + attempt)
    raise AssertionError


def fetch(scratch: Path) -> None:
    """Downloads what isn't there yet, so that it can be run again after an error."""
    scratch.mkdir(parents=True, exist_ok=True)

    def get(entry: tuple[str, dict]) -> None:
        place, package = entry
        name = name_of(place)
        file = scratch / file_of(place, package)
        if file.is_file():
            return
        data = download(f"{REGISTRY}{name}/-/{name}-{package['version']}.tgz")
        if len(data) > MAX_PACKAGE:
            raise SystemExit(f"{name}: larger than expected")
        file.write_bytes(checked(data, package["integrity"], name))
        print(file.name)

    with ThreadPoolExecutor(4) as pool:
        list(pool.map(get, locked().items()))


class Package:
    """A package's files, read from its archive in memory: nothing is unpacked to the disk."""

    def __init__(self, scratch: Path, place: str, locked_as: dict) -> None:
        self.place = place
        self.name = name_of(place)
        self.version = locked_as["version"]
        archive = scratch / file_of(place, locked_as)
        checked(archive.read_bytes(), locked_as["integrity"], self.name)
        self.files: dict[str, str] = {}
        with tarfile.open(archive, "r:gz") as tar:
            for member in tar:
                if not member.isfile() or member.size > MAX_PACKAGE:
                    continue
                # Archives have everything in one folder, mostly "package".
                path = member.name.split("/", 1)[-1]
                if path.endswith((".js", ".cjs", ".json")) or LICENSE_NAMES.match(path):
                    self.files[path] = tar.extractfile(member).read().decode("utf-8", errors="strict")
        self.json = json.loads(self.files["package.json"])
        self.id = f"{self.name}@{self.version}"
        # For a package without a licence file: the text from its repository
        self.pinned_license = "\n".join(locked_as.get("license", []))

    def main(self) -> str:
        return self.export(".") or self.file(self.json.get("main") or "index.js")

    def export(self, path: str) -> str | None:
        """What "exports" gives for require(), if the package has that."""
        exports = self.json.get("exports")
        if exports is None:
            return None
        if isinstance(exports, str) or not any(key.startswith(".") for key in exports):
            exports = {".": exports}
        target = exports.get(path)
        while isinstance(target, (dict, list)):
            if isinstance(target, list):
                target = target[0]
            else:
                target = next((target[key] for key in ("require", "node", "default") if key in target), None)
        return self.file(target) if target else None

    def file(self, path: str) -> str:
        path = posixpath.normpath(path)
        for candidate in (path, f"{path}.js", f"{path}.json", f"{path}/index.js"):
            if candidate in self.files:
                return candidate
        raise SystemExit(f"{self.id}: no file {path}")

    def replaced(self, name: str) -> str | bool | None:
        """What the package wants instead of `name` outside of Node ("browser"); False for nothing."""
        browser = self.json.get("browser")
        if not isinstance(browser, dict):
            return None
        for key in (name, f"{name}.js"):
            if key in browser:
                return browser[key]
        return None

    def license(self) -> str:
        """The licence and notice files' texts, or the one in the lock file."""
        texts = [self.files[name].strip() for name in sorted(self.files) if LICENSE_NAMES.match(name)]
        if texts:
            return "\n\n".join(texts)
        if self.pinned_license:
            return self.pinned_license
        raise SystemExit(f"{self.id}: no licence file; add the text from its repository to the lock file")


class Packer:
    def __init__(self, scratch: Path) -> None:
        self.packages = {place: Package(scratch, place, it) for place, it in locked().items()}
        # package place -> file -> (links, source)
        self.modules: dict[str, dict[str, tuple[dict, str]]] = {}
        self.uses: dict[str, set[str]] = {}

    def find(self, place: str, name: str) -> Package | None:
        """The package `name` as the one at `place` sees it: one below it goes first."""
        return self.packages.get(f"{place}/{name}") or self.packages.get(name)

    def add(self, package: Package, path: str) -> str:
        id = f"{package.id}/{path}"
        modules = self.modules.setdefault(package.place, {})
        if path in modules:
            return id
        source = package.files[path]
        links: dict[str, str | bool] = {}
        modules[path] = (links, source)
        if path.endswith(".json"):
            return id
        for match in REQUIRE.finditer(COMMENT.sub("", source)):
            name = match.group(2)
            if name not in links:
                links[name] = self.link(package, path, name)
        return id

    def link(self, package: Package, path: str, name: str) -> str | bool:
        if name.startswith("."):
            target = posixpath.normpath(posixpath.join(posixpath.dirname(path), name))
            replaced = package.replaced(f"./{target}")
            if replaced is False:
                return False
            return self.add(package, package.file(replaced or target))
        replaced = package.replaced(name)
        if replaced is False:
            return False
        parts = name.split("/", 1)
        other = self.find(package.place, parts[0])
        if other is None:
            raise SystemExit(f"{package.id}/{path}: requires {name}, which isn't pinned")
        self.uses.setdefault(package.place, set()).add(other.place)
        if len(parts) == 1:
            return self.add(other, other.main())
        return self.add(other, other.export(f"./{parts[1]}") or other.file(parts[1]))

    def files_for(self, place: str) -> list[str]:
        seen: list[str] = []

        def visit(it: str) -> None:
            if it not in seen:
                seen.append(it)
                for used in sorted(self.uses.get(it, ())):
                    visit(used)

        visit(place)
        return [self.out_name(it) for it in seen]

    def out_name(self, place: str) -> str:
        package = self.packages[place]
        return f"{package.name}@{package.version}.js"

    def write(self) -> None:
        roots = json.loads(LOCK.read_text(encoding="utf-8"))["libraries"]
        mains = {}
        for name, extra in roots.items():
            package = self.packages[name]
            mains[name] = self.add(package, package.main())
            # Files plugins ask for by their path, such as dayjs's plugins
            for path in extra:
                mains[f"{name}/{path}"] = self.add(package, package.file(path))
        files = {}
        about = []
        for place, modules in sorted(self.modules.items()):
            package = self.packages[place]
            text = [self.header(package)]
            for path, (links, source) in sorted(modules.items()):
                if path.endswith(".json"):
                    source = f"module.exports = {source.strip()};"
                text.append(
                    f"define({json.dumps(f'{package.id}/{path}')}, {json.dumps(links, sort_keys=True)}, "
                    f"function (require, module, exports) {{\n{source.rstrip()}\n}});\n"
                )
            files[self.out_name(place)] = "\n".join(text)
            about.append({
                "name": package.name, "version": package.version, "license": package.json.get("license"),
                "source": f"{REGISTRY}{package.name}/-/{package.name}-{package.version}.tgz",
                "modules": len(modules),
            })
        index = {
            "entries": {name: {"files": self.files_for(name.split("/")[0]), "main": main} for name, main in mains.items()},
            "packages": about,
        }
        files["index.json"] = json.dumps(index, indent=2) + "\n"
        # Only now that nothing can be missing any more
        OUT.mkdir(parents=True, exist_ok=True)
        for old in OUT.glob("*.js"):
            old.unlink()
        for name, text in files.items():
            (OUT / name).write_text(text, encoding="utf-8", newline="\n")
        size = sum(file.stat().st_size for file in OUT.iterdir())
        print(f"{len(about)} packages, {sum(it['modules'] for it in about)} modules, {size / 1024:.0f} KB")
        for place in self.packages:
            if place not in self.modules:
                print(f"not needed: {self.packages[place].id}")

    @staticmethod
    def header(package: Package) -> str:
        text = package.license().replace("*/", "* /").splitlines()
        lines = [
            f"{package.name} {package.version} ({package.json.get('license')}), third-party code, packed unchanged by",
            f"tools/plugin_libs.py from {REGISTRY}{package.name}/-/{package.name}-{package.version}.tgz",
            "",
            *text,
        ]
        return "/*!\n" + "\n".join(f" * {line}".rstrip() for line in lines) + "\n */"


def main() -> None:
    if len(sys.argv) != 3 or sys.argv[1] not in ("fetch", "pack"):
        raise SystemExit(__doc__)
    scratch = Path(sys.argv[2])
    if sys.argv[1] == "fetch":
        fetch(scratch)
    else:
        Packer(scratch).write()


if __name__ == "__main__":
    main()
