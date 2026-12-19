"""reveille-roads.json -> the road file the Directions plugin reads.

usage: python3 -I plugin_roads.py <reveille-roads.json> <out.json>
"""
import json
import sys


def convert(data):
    edges = [e for e in data["edges"] if e["kind"] in ("road", "highway")]
    used = {e["from"] for e in edges} | {e["to"] for e in edges}
    return {
        "version": 1,
        "nodes": [[n["id"], n["x"], n["y"], n["z"]] for n in data["nodes"] if n["id"] in used],
        "roads": [{
            "id": e["id"], "from": e["from"], "to": e["to"], "oneway": bool(e["oneway"]),
            "width": e.get("width") or 0, "kind": e["kind"],
            "roundabout": bool(e.get("roundabout")),
            "guessed": bool(e.get("inferred")) and not e.get("proven"),
            **({"closed": True} if e.get("closed") else {}),
            "points": e["points"],
        } for e in edges],
    }


if __name__ == "__main__":
    with open(sys.argv[1]) as f:
        result = convert(json.load(f))
    with open(sys.argv[2], "w") as f:
        json.dump(result, f, separators=(",", ":"))
    print(len(result["nodes"]), "nodes,", len(result["roads"]), "roads,",
          sum(r["guessed"] for r in result["roads"]), "guessed,",
          sum(r.get("closed", False) for r in result["roads"]), "closed")
