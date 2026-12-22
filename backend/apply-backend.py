"""Verify the adapter against the pinned Study checkout without changing it."""
from pathlib import Path
import sys

if len(sys.argv) != 2:
    raise SystemExit('Usage: python apply-backend.py PATH_TO_ILMAI_REPO')
root = Path(sys.argv[1]).resolve()
source = Path(__file__).resolve().parent / 'src'
if not (root / 'src/lib/mobile-providers.ts').is_file():
    raise SystemExit('Update the Study backend to the release with mobile provider checks.')
for file in source.rglob('*.ts'):
    relative = file.relative_to(source)
    target = root / 'src' / relative
    if (not target.resolve().is_relative_to(root) or not target.is_file()
            or target.read_bytes() != file.read_bytes()):
        raise SystemExit(f'Adapter mismatch in {relative}')
print('Mobile adapters match the Study backend.')
