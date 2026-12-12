"""Check both original Git histories without requiring a remote or network."""
from subprocess import check_output


def git(*args):
    return check_output(["git", *args], text=True).strip()


for game, tip, merge, count in [
    ("dream", "cb0ed6cc02a0d0b02c4ce5465d8d2ecaf74a44ff", "e834302", 6),
    ("nana", "e5103cbdfed1dfea3df2c100901a7dfce5106cda", "c4429fe", 8),
]:
    git("merge-base", "--is-ancestor", merge, "HEAD")
    if git("rev-parse", merge + "^2") != tip:
        raise SystemExit(f"{game}: import has a different parent")
    if git("rev-list", "--count", tip) != str(count):
        raise SystemExit(f"{game}: missing commits, check for shallow checkout")
    if git("rev-parse", f"{merge}:games/{game}") != git("rev-parse", tip + "^{tree}"):
        raise SystemExit(f"{game}: original tree differs from imported tree")
    print(f"{game}: {count} original commits reachable, imported tree matches {tip}")
