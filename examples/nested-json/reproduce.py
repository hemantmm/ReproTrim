import json
import sys
from pathlib import Path

document = json.loads(Path(sys.argv[1]).read_bytes())
for order in document.get("orders", []):
    if order.get("payment", {}).get("status") == "held":
        print("HoldError: order cannot settle", file=sys.stderr)
        sys.exit(7)
