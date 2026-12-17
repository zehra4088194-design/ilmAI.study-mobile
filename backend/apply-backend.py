"""Add a draft mobile adapter to a clean checkout. Never deploy or modify a database."""
from pathlib import Path
import sys
if len(sys.argv) != 2:
    raise SystemExit('Usage: python apply-backend.py PATH_TO_ILMAI_REPO')
root = Path(sys.argv[1]).resolve()
source = Path(__file__).resolve().parent / 'src'
server = root / 'src/lib/supabase/server.ts'
chat = root / 'src/app/api/ai/chat/route.ts'
if not (root / 'package.json').is_file() or not server.is_file() or not chat.is_file():
    raise SystemExit('Not the expected ilmAI repository; no changes made.')
original = server.read_text(encoding='utf-8')
if server.is_symlink() or any((root / folder).is_symlink() for folder in ('src', 'src/lib', 'src/lib/supabase')):
    raise SystemExit('Refusing symlinked auth paths.')

anchor = 'export async function createClient() {\n'
imp = "import { currentMobileClient } from './mobile-context';\n"
if original.count(anchor) != 1 or 'currentMobileClient' in original:
    raise SystemExit('Server auth helper changed or adapter already installed; no changes made.')
if "from '@supabase/ssr'" not in original or "const cookieStore = await cookies();" not in original:
    raise SystemExit('Unexpected auth implementation; no changes made.')
new = imp + original.replace(anchor, anchor + '  const mobile = currentMobileClient();\n  if (mobile) return mobile;\n', 1)
files = [(f, root / 'src' / f.relative_to(source)) for f in source.rglob('*.ts')]
if any(dst.exists() or dst.is_symlink() or not dst.resolve().is_relative_to(root) for _, dst in files):
    raise SystemExit('An adapter file already exists; no changes made.')
for src, dst in files:
    dst.parent.mkdir(parents=True, exist_ok=True)
    dst.write_bytes(src.read_bytes())
server.write_text(new, encoding='utf-8')
print('Draft mobile adapter added. Review git diff and run npm run typecheck and tests. Do not deploy untested.')
