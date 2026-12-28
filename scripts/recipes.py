#!/usr/bin/env python3
"""Puts a CSV of recipes, straight from Google Sheets, into the app.

    scripts/recipes.py ~/Downloads/recipes.csv

Checks every row, dates the new ones and says what changed. Nothing is written if something's
wrong. Afterwards run the tests, which check that every ingredient is in ingredients.csv.
"""

import csv
import datetime
import io
import pathlib
import sys
import unicodedata

APP = pathlib.Path(__file__).resolve().parent.parent / "tool/src/main/assets/recipes.csv"
COLUMNS = ["Name", "Category", "Parts", "Imperial", "Metric", "Instructions", "Background", "Glass", "Ice", "Garnish", "Tags", "Source", "Added"]
UNITS = ["Metric", "Imperial", "Parts"]
CATEGORIES = ["Whisky", "Rum", "Gin", "Vodka", "Mezcal", "Brandy", "Wine", "Malt", "Liqueurs", "Bitters", "Other"]
ALSO = {"whiskey": "Whisky", "whisk(e)y": "Whisky", "liqueur": "Liqueurs"}


def key(name):
    plain = unicodedata.normalize("NFD", name.strip().lower())
    return "".join(c for c in plain if not unicodedata.combining(c))


def read(path):
    with open(path, encoding="utf-8-sig", newline="") as file:
        rows = list(csv.DictReader(file))
    return [{(k or "").strip().title(): (v or "").replace("\r\n", "\n").strip() for k, v in row.items() if isinstance(v, str)} for row in rows]


def main():
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    rows = [row for row in read(sys.argv[1]) if any(row.values())]
    old = {key(row["Name"]): row for row in read(APP)}

    problems, seen, recipes = [], set(), []
    for number, row in enumerate(rows, start=1):
        name = row.get("Name", "")
        label = name or f"Recipe {number}"
        wanted = row.get("Category", "").lower()
        category = ALSO.get(wanted) or next((c for c in CATEGORIES if c.lower() == wanted), None)
        if not name:
            problems.append(f"{label}: no name")
        if key(name) in seen:
            problems.append(f"{label}: in the file twice")
        if category is None:
            problems.append(f"{label}: category “{row.get('Category', '')}” isn't one of {', '.join(CATEGORIES)}")
        lines = {units: row[units].split("\n") for units in UNITS if row.get(units)}
        if not lines:
            problems.append(f"{label}: no ingredients in Metric, Imperial or Parts")
        if len({len(written) for written in lines.values()}) > 1:
            counts = ", ".join(f"{len(written)} in {units}" for units, written in lines.items())
            problems.append(f"{label}: the columns don't have the same number of ingredients ({counts})")
        seen.add(key(name))
        added = row.get("Added") or old.get(key(name), {}).get("Added") or datetime.date.today().isoformat()
        recipes.append({**{c: row.get(c, "") for c in COLUMNS}, "Category": category, "Added": added})
    if not rows:
        problems.append("no recipes in the file")
    if problems:
        sys.exit("\n".join(problems))

    out = io.StringIO()
    writer = csv.DictWriter(out, COLUMNS, lineterminator="\n")
    writer.writeheader()
    writer.writerows(recipes)
    APP.write_text(out.getvalue(), encoding="utf-8")

    new = {key(r["Name"]): r for r in recipes}
    groups = {
        "New": [r["Name"] for k, r in new.items() if k not in old],
        "Changed": [r["Name"] for k, r in new.items() if k in old and any(r[c] != old[k].get(c, "") for c in COLUMNS)],
        "Removed": [r["Name"] for k, r in old.items() if k not in new],
    }
    print(f"{len(recipes)} recipes")
    for title, names in groups.items():
        if names:
            print(f"{title}: {', '.join(names)}")


if __name__ == "__main__":
    main()
