"""Apply the Duo's platform compatibility patches to the pinned Android projects."""
import argparse
from collections import defaultdict
import os
from pathlib import Path
import subprocess
import tempfile
import xml.etree.ElementTree as ET

TOOLS = Path(__file__).resolve().parent
UPSTREAM = {
    "restlessos": ("https://github.com/cawilliamson/treble_restlessos.git",
                   "d58f0ccc025d9574f36cb63e14cffdf4453072cd"),
    "duo-de": ("https://github.com/Archfx/duo-de.git",
               "0c5df2bd2a12f2228a62abc55e733c1d10975047"),
}


def git(repo, *args, **kwargs):
    return subprocess.run(["git", "-C", repo, *args], check=True,
                          stdout=subprocess.PIPE, **kwargs).stdout


def patch_inputs(source):
    cache = source / ".repo" / "duo-inputs"
    for name, (url, commit) in UPSTREAM.items():
        repo = cache / name
        repo.mkdir(parents=True, exist_ok=True)
        if not (repo / "HEAD").exists():
            git(repo, "init", "--bare", "--quiet")
        if subprocess.run(["git", "-C", repo, "cat-file", "-e", commit + "^{commit}"],
                          stderr=subprocess.DEVNULL).returncode:
            git(repo, "fetch", "--depth=1", "--no-tags", url, commit)
    patches = defaultdict(list)
    for line in (TOOLS / "compat.series").read_text().splitlines():
        project, path = line.split()
        origin, name = path.split("/", 1)
        data = ((TOOLS / path).read_bytes() if origin == "compat" else
                git(cache / origin, "show", f"{UPSTREAM[origin][1]}:{name}"))
        patches[project].append(data.replace(b"\r\n", b"\n"))
    return patches


def apply_project(repo, base, patches, check_only):
    head = git(repo, "rev-parse", "HEAD").decode().strip()
    if head != base:
        raise SystemExit(f"{repo}: expected pinned revision {base}, found {head}")
    with tempfile.TemporaryDirectory() as tmp:
        env = {**os.environ, "GIT_INDEX_FILE": str(Path(tmp) / "index")}
        git(repo, "read-tree", base, env=env)
        for patch in patches:
            git(repo, "apply", "--cached", "--whitespace=nowarn", "-", input=patch, env=env)
        delta = git(repo, "diff", "--cached", "--binary", base, env=env)
    if check_only:
        return
    applied = subprocess.run(["git", "-C", repo, "apply", "--reverse", "--index",
                              "--check", "-"], input=delta, stderr=subprocess.DEVNULL)
    if applied.returncode == 0:
        return
    git(repo, "apply", "--index", "--whitespace=nowarn", "-", input=delta)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("source", type=Path)
    parser.add_argument("--check-only", action="store_true",
                        help="validate the patches against the pinned Git objects")
    args = parser.parse_args()
    projects = {p.get("path", p.attrib["name"]): p.attrib["revision"] for p in
                ET.parse(TOOLS / "manifest.xml").findall("project")}
    for project, patches in patch_inputs(args.source.resolve()).items():
        print(f"{project}: {len(patches)} patches", flush=True)
        apply_project(args.source / project, projects[project], patches, args.check_only)


if __name__ == "__main__":
    main()
