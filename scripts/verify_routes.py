"""Compare Spring MVC routes with the numbered WingGo API contract, offline."""
from collections import Counter
from pathlib import Path
import re

ROOT = Path(__file__).resolve().parents[1]
SERVER = ROOT / 'winggo-server'
CONTRACT = ROOT / 'docs' / '03_概要设计说明书.md'


def source_routes():
    controllers = SERVER / 'system-provider/src/main/java/com/winggo'
    for file in sorted(controllers.rglob('*Controller.java')):
        source = file.read_text(encoding='utf-8')
        if file.name == 'ApiErrorController.java':
            continue
        base = re.search(r'@RequestMapping\("/v1([^"]*)"\)', source)
        if not base:
            raise ValueError(f'Unsupported controller mapping: {file}')
        pattern = r'^\s*@(Get|Put|Post|Delete|Patch)Mapping(?:\("([^"]*)"\))?\s*(?=$|public\b|@)'
        for verb, route in re.findall(pattern, source, re.M):
            yield verb.upper(), base[1] + route, file


def main():
    md = CONTRACT.read_text(encoding='utf-8')
    md += (ROOT / 'docs' / '08_翼小递客服.md').read_text(encoding='utf-8')
    md += (ROOT / 'docs' / '09_v1.1.0.md').read_text(encoding='utf-8')
    spec = re.findall(r'^\| ([A-K]-\d+) \| (GET|PUT|POST|DELETE|PATCH) `([^`]+)`', md, re.M)
    expected = Counter((verb, path) for _, verb, path in spec)
    actual = Counter((verb, path) for verb, path, _ in source_routes())
    if not spec or len(set(i for i, _, _ in spec)) != len(spec) or len(expected) != len(spec):
        raise SystemExit('Missing or duplicate contract entries')
    if expected != actual:
        raise SystemExit(f'Missing: {expected - actual}\nExtra: {actual - expected}')
    print(f'PASS: {len(expected)} distinct method/path pairs in /api/v1. Static check only.')


if __name__ == '__main__':
    main()
