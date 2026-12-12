#!/usr/bin/env python3
"""
Dynamically subsets a source CJK TTF font for Nana's Compose Multiplatform (WasmJS) Canvas UI.

Why?
- Long static prose (Rules guide, Japanese/Traditional tribute "宮野華也", clickable links) is rendered
  via Compose `WebElementView` using the browser's built-in system fonts (0 KB font cost!).
- Only interactive Canvas UI text + player nicknames need the bundled TTF.
- This script scans all Kotlin UI/core source files (skipping raw HTML blocks inside WebHtmlBlock),
  unions them with full ASCII + common punctuation + top ~1,200 everyday Chinese nickname characters,
  and runs `hb-subset` (HarfBuzz) to produce a compact TTF (~55-65% smaller than a full GB2312 subset!).

Usage:
  python3 scripts/subset_font.py --input /path/to/full_cjk.ttf --output composeApp/src/commonMain/composeResources/font/nana_zh.ttf
"""

from __future__ import annotations

import argparse
import glob
import os
import re
import shutil
import subprocess
import tempfile
from pathlib import Path

# Top everyday Chinese characters, common surnames, cute nickname words, and CJK punctuation
COMMON_NICKNAME_CHARS = (
    "的一是在不了有和人这中大为上个国我以要他时来用们生到作地于出就分对成会可主发年动同工也能下过子说产种面而方后多定行学法所民得经十三之进着等部度家电力里如水化高自二理起小物现实加量都两体制机当使点从业本去把性好应开它合还因由其些然前外天政四日那社义事平形相全表间样与关各重新线内数正心反你明看原又么利比或但质气第向道命此变条只没结解问意建月公无系军很情者最立代想已通并提直题党程展五果料象员革位入常文总次品式活设及管特件长求老头基资边流路级少图山统接知较将组见计别她手角期根论运农指几九区强放决西被干做必战先回则任取据处队南给色光门即保治北造百规热领七海口东导器压志世金增争济阶油思术极交受联什认六共权收证改清己美再采转更单风切打白教速花带安场身车例真务具万每目至达走积示议声报斗完类八离华名确才科张信马节话米整空元况今集温传土许步群广石记需段研界拉林律叫且究观越织装影算低持音众书布复容儿须际商非验连断深难近矿千周委素技备半办青省列习响约支般史感劳便团往酸历市克何除消构府称太准精值号率族维划选标写存候毛亲快效斯院查江型眼王按格养易置派层片始却专状育厂京识适属圆包火住调满县局照参红细引听该铁价严"
    "龙飞凤舞雪雨霜云雾雷电星辰日月春秋冬夏东西南北中青赤黄黑白紫蓝绿粉橙灰棕金银铜铁玉珠宝石水晶冰霜风花雪月山水田园森林草木松柏竹梅兰菊荷莲桃李杏梨枣瓜豆茶糖盐油米麦面酒奶咖饼糕果蛋鱼虾蟹肉菜汤粥饭饺包卷饼酥派酱醋"
    "猫狗熊兔狐狼虎狮象鹿羊牛马猪鸡鸭鹅鸟鹰鸽燕雀蝶蜂蝉蛙蛇龟鲸鲨海豚企鹅熊猫考拉松鼠刺猬仓鼠水獭柴犬柯基橘猫布偶英短美短"
    "阿小小大大老老帅美萌酷甜辣香暖静清浅深远近高低快慢强弱轻重软硬新旧好坏真假善恶喜怒哀乐欢笑哭闹呆傻聪慧灵巧乖淘气皮懒胖瘦高矮"
    "赵钱孙李周吴郑王冯陈褚卫蒋沈韩杨朱秦尤许何吕施张孔曹严华金魏陶姜戚谢邹喻柏水窦章云苏潘葛奚范彭郎鲁韦昌马苗凤花方俞任袁柳酆鲍史唐费廉岑薛雷贺倪汤滕殷罗毕郝邬安常乐于时傅皮卞齐康伍余元卜顾孟平黄和穆萧尹姚邵湛汪祁毛禹狄米贝明臧计伏成戴谈宋茅庞熊纪舒屈项祝董梁杜阮蓝闵席季麻强贾路娄危江童颜郭梅盛林刁钟徐邱骆高夏蔡田樊胡凌霍虞万支柯昝管卢莫经房裘缪干解应宗丁宣贲邓郁单杭洪包诸左石崔吉钮龚程嵇邢滑裴陆荣翁荀羊於惠甄曲家封芮羿储靳汲邴糜松井段富巫乌焦巴弓牧隗山谷车侯宓蓬全郗班仰秋仲伊宫宁仇栾暴甘钭厉戎祖武符刘景詹束龙叶幸司韶郜黎蓟薄印宿白怀蒲邰从鄂索咸籍赖卓蔺屠蒙池乔阴郁胥能苍双闻莘党翟谭贡劳逄姬申扶堵冉宰郦雍郤璩桑桂濮牛寿通边扈燕冀郏浦尚农温别庄晏柴瞿阎充慕连茹习宦艾鱼容向古易慎戈廖庾终暨居衡步都耿满弘匡国文寇广禄阙东欧殳沃利蔚越夔隆师巩厍聂晁勾敖融冷訾辛阚那简饶空曾毋沙乜养鞠须丰巢关蒯相查后荆红游竺权逯盖益桓公"
    "杰豪俊宇轩泽霖晨阳皓轩睿明博涵嘉琪欣怡梓涵诗涵语桐依诺思源子墨亦辰一诺沐宸宇航浩然致远明轩天佑锦程逸凡清风明月星河沧海浮生若梦初见倾心安暖素锦流年微凉浅笑淡然无忧自在逍遥江湖客少年游书生侠客旅人极客码农牌圣雀神赌侠学霸萌新大佬咸鱼摸鱼锦鲤欧皇非酋"
    "零一二三四五六七八九十百千万亿甲乙丙丁戊己庚辛壬癸子丑寅卯辰巳午未申酉戌亥"
    "，。！？：；“”‘’（）【】《》—–…·、×≠✓★☆•●"
)


def collect_project_chars(root: Path) -> set[str]:
    chars: set[str] = set()
    # Full printable ASCII
    for cp in range(0x20, 0x7F):
        chars.add(chr(cp))
    # Common nickname & punctuation set
    for ch in COMMON_NICKNAME_CHARS:
        chars.add(ch)

    # Scan all Kotlin sources in composeApp & shared-core (excluding HTML triple-quoted blocks rendered by browser DOM)
    patterns = [
        str(root / "composeApp/src/commonMain/kotlin/**/*.kt"),
        str(root / "shared-core/src/commonMain/kotlin/**/*.kt"),
        str(root / "shared-protocol/src/commonMain/kotlin/**/*.kt"),
        str(root / "deploy/cloudflare-web/src/worker.ts"),
    ]
    for pat in patterns:
        for path in glob.glob(pat, recursive=True):
            text = Path(path).read_text(encoding="utf-8")
            # Strip raw HTML triple-quoted literals used inside WebHtmlBlock (rendered by browser native fonts!)
            stripped = re.sub(r'"""[\s\S]*?"""', "", text)
            for ch in stripped:
                if ord(ch) >= 0x20:
                    chars.add(ch)
    return chars


def main() -> None:
    parser = argparse.ArgumentParser(description="Subset CJK TTF font for Nana Compose WebAssembly UI")
    parser.add_argument("--input", required=True, help="Path to source TTF/OTF font")
    parser.add_argument(
        "--output",
        default="composeApp/src/commonMain/composeResources/font/nana_zh.ttf",
        help="Destination subset TTF path",
    )
    args = parser.parse_args()

    root = Path(__file__).resolve().parent.parent
    src = Path(args.input).resolve()
    dst = (root / args.output) if not Path(args.output).is_absolute() else Path(args.output)

    if not src.exists():
        raise SystemExit(f"Source font not found: {src}")

    hb_subset = shutil.which("hb-subset")
    if not hb_subset:
        raise SystemExit("hb-subset not found. Install harfbuzz (e.g. `brew install harfbuzz`).")

    chars = collect_project_chars(root)
    text_blob = "".join(sorted(chars))

    dst.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.NamedTemporaryFile("w", encoding="utf-8", suffix=".txt", delete=False) as tf:
        tf.write(text_blob)
        text_file = tf.name

    tmp_out = str(dst) + ".tmp.ttf"
    try:
        subprocess.run(
            [
                hb_subset,
                str(src),
                f"--text-file={text_file}",
                f"--output-file={tmp_out}",
                "--layout-features=*",
            ],
            check=True,
        )
        os.replace(tmp_out, dst)
    finally:
        if os.path.exists(text_file):
            os.remove(text_file)
        if os.path.exists(tmp_out):
            os.remove(tmp_out)

    src_kb = src.stat().st_size / 1024
    dst_kb = dst.stat().st_size / 1024
    ratio = (1.0 - dst_kb / src_kb) * 100 if src_kb > 0 else 0.0
    print(f"Subset complete: {len(chars)} target codepoints | {src_kb:.1f} KB -> {dst_kb:.1f} KB ({ratio:.1f}% smaller)")


if __name__ == "__main__":
    main()
