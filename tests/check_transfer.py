# /// script
# requires-python = ">=3.10"
# dependencies = ["opencv-python-headless==5.1.0.95"]
# ///
"""Check that Phone's tab bar moves screens in an uncropped Duo 2 recording.

Use a full-resolution screenshot with the Phone tabs visible only on the
origin and an open-book recording ending after release, with Phone still open.
"""

import argparse
from pathlib import Path

import cv2


def tab_strip(image, side):
    height, width = image.shape[:2]
    pane_width = round(1344 * width / 2754)
    x = 0 if side == "left" else width - pane_width
    return image[round(1640 * height / 1892):round(1800 * height / 1892), x:x + pane_width]


def score(reference, candidate):
    height, width = candidate.shape
    expected = cv2.resize(reference, (width, height), interpolation=cv2.INTER_AREA)
    return float(cv2.matchTemplate(candidate, expected, cv2.TM_CCOEFF_NORMED)[0, 0])


def check(before_path, recording_path, origin):
    destination = "right" if origin == "left" else "left"
    before = cv2.imread(str(before_path), cv2.IMREAD_GRAYSCALE)
    if before is None or before.shape != (1892, 2754):
        raise ValueError("Expected a 2754 by 1892 before screenshot in book posture")
    reference = tab_strip(before, origin)
    if reference.std() < 5 or score(reference, tab_strip(before, destination)) >= 0.75:
        raise ValueError("The source tab strip is blank or already matches the peer screen")

    movie = cv2.VideoCapture(str(recording_path))
    count = 0
    last = None
    try:
        while True:
            ok, frame = movie.read()
            if not ok:
                break
            last = frame
            count += 1
    finally:
        movie.release()
    if last is None:
        raise ValueError("Could not decode the recording")
    height, width = last.shape[:2]
    if abs(width / height - 2754 / 1892) > 0.01:
        raise ValueError("Recording must show the full open-book frame")
    last = cv2.cvtColor(last, cv2.COLOR_BGR2GRAY)
    source_score = score(reference, tab_strip(last, origin))
    dest_score = score(reference, tab_strip(last, destination))
    scores = f"origin={source_score:.3f}, destination={dest_score:.3f}"
    if source_score >= 0.75 or dest_score <= 0.85:
        raise ValueError(f"Phone tab strip did not finish on the {destination} screen ({scores})")
    print(f"PASS: Phone tab strip finished on the {destination} screen ({count} frames, {scores})")


def main():
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("origin", choices=("left", "right"))
    cli.add_argument("before", type=Path)
    cli.add_argument("recording", type=Path)
    args = cli.parse_args()
    try:
        check(args.before, args.recording, args.origin)
    except (ValueError, cv2.error) as exc:
        cli.exit(1, f"FAIL: {exc}\n")


if __name__ == "__main__":
    main()
