import json
import sys
from pathlib import Path

items = json.loads(Path(sys.argv[1]).read_bytes())
if isinstance(items, list) and 17 in items and 231 in items:
    print("BatchConflictError: conflicting event IDs", file=sys.stderr)
    sys.exit(23)
