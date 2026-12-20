import json
import sys
from pathlib import Path

document = json.loads(Path(sys.argv[1]).read_bytes())
if document.get("format") != "v2":
    print("FormatError: missing protocol version", file=sys.stderr)
    sys.exit(9)
if "replay" in document.get("events", []):
    print("ReplayError: duplicate event", file=sys.stderr)
    sys.exit(9)
