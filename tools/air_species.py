"""Writes the table of Pokémon that are in the air by nature, for the V3 camera's air layer (anime-movement-plan.md §7).

Cobblemon keeps a species' behaviour (``moving.fly.canFly``) in its server data, and its species sync does not send it to
clients: on a server, every Pokémon read as a walker (2026-12-07). So the client reads this table instead, built from
the species files inside Cobblemon's jar:

  flies       behaviour.moving.fly.canFly is true
  levitates   Levitate among its abilities (hidden ability included), and not a flyer

Run: python tools/air_species.py <path to Cobblemon-fabric-*.jar>   (rewrites the file; never edit it by hand)
"""
import json
import os
import sys
import zipfile

HERE = os.path.dirname(__file__)
OUT = os.path.join(HERE, "..", "src", "main", "resources", "assets", "cobblemon_battle_showtime", "air_species.json")
SPECIES = "data/cobblemon/species/"


def levitates(species):
    abilities = list(species.get("abilities") or [])
    for form in species.get("forms") or []:
        abilities += form.get("abilities") or []
    return any(str(a).split(":")[-1] == "levitate" for a in abilities)


def main():
    if len(sys.argv) != 2:
        sys.exit("usage: python tools/air_species.py <Cobblemon-fabric-*.jar>")
    flies, floats = set(), set()
    with zipfile.ZipFile(sys.argv[1]) as jar:
        for name in jar.namelist():
            if not (name.startswith(SPECIES) and name.endswith(".json")):
                continue
            try:
                species = json.loads(jar.read(name))
            except ValueError:
                continue
            key = os.path.basename(name)[:-5].lower()
            if (((species.get("behaviour") or {}).get("moving") or {}).get("fly") or {}).get("canFly"):
                flies.add(key)
            elif levitates(species):
                floats.add(key)
    table = {"flies": sorted(flies), "levitates": sorted(floats)}
    with open(OUT, "w", encoding="utf-8", newline="\n") as f:
        json.dump(table, f, indent=None, separators=(",", ":"))
        f.write("\n")
    print(f"{len(flies)} flyers, {len(floats)} levitating -> {os.path.normpath(OUT)}")


if __name__ == "__main__":
    main()
