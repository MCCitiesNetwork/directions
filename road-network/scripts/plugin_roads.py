"""reveille-roads.json -> the road file the Directions plugin reads.

usage: python3 -I plugin_roads.py <reveille-roads.json> <out.json> [<reveille-lanes.json>]

The lanes file, from ./gradlew measureLanes, says where each way's lane runs on roads with a divider.
"""
import json
import sys


def convert(data, lanes=None):
    lanes = lanes or {}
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
            **({"lanes": lanes[str(e["id"])]} if str(e["id"]) in lanes and not e["oneway"] else {}),
            "points": e["points"],
        } for e in edges],
    }


if __name__ == "__main__":
    with open(sys.argv[1]) as f:
        source = json.load(f)
    measured = {}
    if len(sys.argv) > 3:
        with open(sys.argv[3]) as f:
            measured = json.load(f)
    result = convert(source, measured)
    with open(sys.argv[2], "w") as f:
        json.dump(result, f, separators=(",", ":"))
    print(len(result["nodes"]), "nodes,", len(result["roads"]), "roads,",
          sum(r["guessed"] for r in result["roads"]), "guessed,",
          sum(r.get("closed", False) for r in result["roads"]), "closed,",
          sum("lanes" in r for r in result["roads"]), "with measured lanes")
