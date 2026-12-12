"""用两款游戏现有字体的字符并集生成一份 Noto Sans SC 静态字体。"""
import argparse
from hashlib import sha256
from pathlib import Path
import subprocess
from tempfile import TemporaryDirectory


def characters(font):
    raw = subprocess.check_output(
        ["fc-query", "-i", "0", "--format", "%{charset}", str(font)], text=True
    )
    result = set()
    for item in raw.split():
        bounds = item.split("-")
        result.update(range(int(bounds[0], 16), int(bounds[-1], 16) + 1))
    if not result:
        raise ValueError(f"空字符集 {font}")
    return result


def main():
    root = Path(__file__).resolve().parents[1]
    fonts = Path("composeApp/src/commonMain/composeResources/font")
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("master", type=Path, help="Noto Sans SC 原始可变字体路径")
    parser.add_argument("--out", type=Path, default=root / "platform/fonts/zh.ttf", help="并集字体文件")
    parser.add_argument("--nana", type=Path, default=root / "games/nana" / fonts / "nana_zh.ttf")
    parser.add_argument("--dream", type=Path, default=root / "games/dream" / fonts / "samedream_zh.ttf")
    args = parser.parse_args()
    union = characters(args.nana) | characters(args.dream)
    with TemporaryDirectory() as tmp:
        font = Path(tmp) / "union.ttf"
        points = Path(tmp) / "codepoints.txt"
        points.write_text(",".join(f"{cp:04X}" for cp in sorted(union)), encoding="ascii")
        subprocess.run([
            "hb-subset", str(args.master), f"--unicodes-file={points}",
            "--variations=wght=500", "--no-hinting", f"--output-file={font}"
        ], check=True)
        missing = sorted(union - characters(font))
        if missing:
            raise ValueError(f"缺少 {len(missing)} 个码位，首个为 U+{missing[0]:04X}")
        data = font.read_bytes()
    digest = sha256(data).hexdigest()
    args.out.parent.mkdir(parents=True, exist_ok=True)
    args.out.write_bytes(data)
    print(f"{len(union)} 个码位，{len(data):,} 字节，{args.out}，SHA-256 {digest}")


if __name__ == "__main__":
    main()
