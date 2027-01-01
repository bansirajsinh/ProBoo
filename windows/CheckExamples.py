# Run only reviewed, built-in lessons. Never execute imported PDF text.
from contextlib import redirect_stdout
from pathlib import Path
import io, sys, warnings
warnings.simplefilter('error')
here = Path(__file__).resolve().parent
outputs = []
titles = set()
for row in (here/'Course.txt').read_text(encoding='utf-8-sig').splitlines():
    if not row or row.startswith('@'):
        continue
    title, body, code, tip, question, answer, lab = row.split('|')
    assert all(row.split('|')) and title not in titles, title
    titles.add(title)
    log = io.StringIO()
    try:
        with redirect_stdout(log):
            exec(compile(code.replace('~','\n'), title, 'exec'), {})
    except Exception as ex:
        print(title, type(ex).__name__, ex)
        raise
    value = '\n'.join(line.rstrip() for line in log.getvalue().strip().splitlines())
    assert value and '~' not in value and 'Traceback' not in value, title
    outputs.append(value.replace('\n','~'))
assert len(outputs) == 69
path = here / 'Outputs.txt'
if '--update' in sys.argv:
    path.write_text('\n'.join(outputs)+'\n',encoding='utf-8')
else:
    saved = path.read_text(encoding='utf-8').splitlines()
    assert saved == outputs, 'Output differs. Check library versions and review before updating.'
print('Ran and verified', len(outputs), 'self-contained lessons.')
