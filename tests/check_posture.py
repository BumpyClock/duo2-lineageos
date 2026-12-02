"""Check closed-power and fold-to-answer behavior in a patched Android source tree.

Run with Python 3.9+ and a JDK 17+ on PATH. The fixtures substitute Android
services and sensor readings while compiling the production policy methods.
"""

import argparse
from pathlib import Path
import re
import subprocess
from tempfile import TemporaryDirectory


ANDROID_DECLARATION = re.compile(r"^(?:package |import android\.)[^;\n]+;[ \t]*$", re.MULTILINE)
FIXTURES = Path(__file__).resolve().parent / "fixtures"
TELECOM = Path("packages/services/Telecomm/src/com/android/server/telecom")
CASES = {
    "ClosedPowerFixture": [
        Path("frameworks/base/services/core/java/com/android/server/policy/DuoClosedPowerGesture.java")
    ],
    "FoldAnswerFixture": [TELECOM / "DuoFoldAnswer.java", TELECOM / "DuoRingPosture.java"],
}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("android_tree", type=Path, help="Android tree with the Duo patches applied")
    args = parser.parse_args()
    for name, files in CASES.items():
        with TemporaryDirectory() as directory:
            sources = []
            for relative in files:
                source = args.android_tree / relative
                if not source.is_file():
                    parser.error(f"Missing production source: {source}")
                text = source.read_text(encoding="utf-8")
                local = Path(directory) / source.name
                local.write_text(ANDROID_DECLARATION.sub("", text), encoding="utf-8")
                sources.append(local)
            subprocess.run(["javac", "-encoding", "UTF-8", "-d", directory,
                            *sources, FIXTURES / f"{name}.java"], check=True)
            subprocess.run(["java", "-cp", directory, name], check=True)


if __name__ == "__main__":
    main()
