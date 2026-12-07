"""Writes the choreography table of the V3 camera's anime-style movement (anime-movement-plan.md section 8).

Reads tools/move_data.json (exported from Cobblemon's Showdown) and writes, for each move that needs more than its
damage category, the tags the client's Choreographer reads:

  contact     a physical move that touches its target: a dash to contact
  multihit    several hits: the hold restarts at each one
  priority    a positive priority: a much faster dash
  pivot       hits (or is used), then heads home for the recall (U-turn, Volt Switch...)
  force       blows its target back toward its trainer before the recall (Roar, Dragon Tail...)
  recoil      the user staggers after its own hit
  protect     goes home first, then holds (Protect, Detect, King's Shield...)
  substitute  goes home, where the doll stands
  charge      two turns: charges at home on the first, fires on the second
  semi        two turns out of reach (Fly, Dig...): left to the air layer (step 4)
  self        aimed at itself or its side: no travel

Run: python tools/choreography.py   (rewrites the file; never edit it by hand)
"""
import json
import os

HERE = os.path.dirname(__file__)
DATA = os.path.join(HERE, "move_data.json")
OUT = os.path.join(HERE, "..", "src", "main", "resources", "assets", "cobblemon_battle_showtime", "choreography.json")

SELF_TARGETS = {"self", "allySide", "allies", "allyTeam", "adjacentAllyOrSelf", "adjacentAlly", "all"}
PROTECT = {"protect", "kingsshield", "spikyshield", "banefulbunker", "silktrap", "obstruct", "burningbulwark"}
SEMI = {"fly", "dig", "dive", "bounce", "phantomforce", "shadowforce", "skydrop"}
FORCE = {"roar", "whirlwind", "dragontail", "circlethrow"}
# Self-switching moves that don't travel: the Pokémon is simply recalled where it stands.
NO_TRAVEL_SWITCH = {"batonpass", "teleport", "shedtail", "revivalblessing"}


def tags(move_id, move):
    out = []
    flags = set(move.get("flags") or [])
    if move["category"] == "physical" and "contact" in flags:
        out.append("contact")
    if move.get("multihit"):
        out.append("multihit")
    if (move.get("priority") or 0) > 0 and move["category"] != "status":
        out.append("priority")
    if move.get("selfSwitch") and move_id not in NO_TRAVEL_SWITCH:
        out.append("pivot")
    if move_id in FORCE:
        out.append("force")
    if move.get("recoil"):
        out.append("recoil")
    if move.get("volatile") in PROTECT or move_id in PROTECT:
        out.append("protect")
    if move.get("volatile") == "substitute":
        out.append("substitute")
    if move_id in SEMI:
        out.append("semi")
    elif "charge" in flags:
        out.append("charge")
    if move.get("target") in SELF_TARGETS:
        out.append("self")
    return out


def main():
    with open(DATA, encoding="utf-8") as f:
        data = json.load(f)
    table = {}
    for move_id in sorted(data):
        t = tags(move_id, data[move_id])
        if t:
            table[move_id] = t
    with open(OUT, "w", encoding="utf-8", newline="\n") as f:
        json.dump(table, f, indent=None, separators=(",", ":"), sort_keys=True)
        f.write("\n")
    print(f"{len(table)} moves tagged -> {os.path.normpath(OUT)}")


if __name__ == "__main__":
    main()
