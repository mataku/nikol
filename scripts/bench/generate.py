#!/usr/bin/env python3
import random
import sys
from pathlib import Path

WORDS = "the quick brown fox jumps over lazy dog while error warning info request response 200 404 /usr/local/bin main thread".split()
JAPANESE = "日本語の文章を端末に大量に出力して表示速度を測定するための漢字とひらがなとカタカナの混ざった行です"


def ascii_line():
    return " ".join(random.choice(WORDS) for _ in range(random.randint(4, 20))) + "\n"


def japanese_line():
    return JAPANESE[random.randint(0, 10):random.randint(20, len(JAPANESE))] + "\n"


def color_line():
    return "".join(f"\x1b[38;5;{random.randint(16, 231)}m{random.choice(WORDS)}\x1b[0m " for _ in range(10)) + "\n"


def write(path, size, line):
    with open(path, "wb") as file:
        written = 0
        while written < size:
            written += file.write("".join(line() for _ in range(2000)).encode())


random.seed(1)
directory = Path(sys.argv[1])
directory.mkdir(parents=True, exist_ok=True)
write(directory / "ascii.txt", 100 << 20, ascii_line)
write(directory / "japanese.txt", 50 << 20, japanese_line)
write(directory / "sgr.txt", 50 << 20, color_line)
