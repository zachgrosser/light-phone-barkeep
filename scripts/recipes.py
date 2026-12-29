#!/usr/bin/env python3
"""Puts a CSV of recipes, straight from Google Sheets, into the app.

    scripts/recipes.py ~/Downloads/recipes.csv

Checks every row, dates the new ones and says what changed. Nothing is written if something's
wrong. Afterwards run the tests, which check that every ingredient is in ingredients.csv.
"""

import csv
import datetime
import fractions
import io
import pathlib
import re
import sys
import unicodedata

APP = pathlib.Path(__file__).resolve().parent.parent / "tool/src/main/assets/recipes.csv"
COLUMNS = ["Name", "Category", "Parts", "Imperial", "Metric", "Instructions", "Substitutions", "Background", "Glass", "Ice", "Garnish", "Tags", "Source", "Added"]
UNITS = ["Metric", "Imperial", "Parts"]
HEADERS = {
    "Ingredients (Metric)": "Metric", "Ingredients (Imperial)": "Imperial",
    "Ingredients (Part)": "Parts", "Ingredients (Parts)": "Parts", "Steps": "Instructions",
}
CATEGORIES = ["Whisky", "Rum", "Gin", "Vodka", "Mezcal", "Brandy", "Wine", "Malt", "Liqueur", "Bitters", "Other"]
# These get a heading of their own in the recipe list, like in HEADINGS in OwnRecipes.kt.
NARROWER = ["Cachaça", "Cognac", "Shot", "Tequila"]
WINES = ["Red", "White", "Orange", "Rosé", "Sparkling", "Dessert", "Fortified", "Aromatized"]
ALSO = {"whiskey": "Whisky", "whisk(e)y": "Whisky", "liqueurs": "Liqueur", "cachaca": "Cachaça", "shots": "Shot"}
GLYPHS = {"½": "1/2", "¼": "1/4", "¾": "3/4", "⅓": "1/3", "⅔": "2/3", "⅛": "1/8", "⅜": "3/8", "⅝": "5/8", "⅞": "7/8"}


def key(name):
    plain = unicodedata.normalize("NFD", name.strip().lower())
    return "".join(c for c in plain if not unicodedata.combining(c))


COUNTED = re.compile(r"(tsp|tbsp|teaspoon|tablespoon|barspoon|dash|drop|splash|pinch)", re.I)
AMOUNT = re.compile(r"(\d+ \d+/\d+|\d+/\d+|\d*\.\d+|\d+)\s*(ml|cl|oz|parts?)?\b\s*(.*)", re.I)


def amount(line):
    """The number a line starts with, its unit and the rest: (60.0, "ml", "white rum")."""
    match = AMOUNT.match(re.sub("[½¼¾⅓⅔⅛⅜⅝⅞]", lambda m: f" {GLYPHS[m[0]]}", line).strip())
    if not match:
        return None, "", line
    number = float(sum(fractions.Fraction(piece) for piece in match[1].split()))
    return number, (match[2] or "").lower(), match[3]


def poured(lines):
    """Which lines are measured in ml, cl or oz, going by the other columns."""
    known = [lines[units] for units in ("Metric", "Imperial") if units in lines]
    return [any(amount(line)[1] for line in same) for same in zip(*known)]


def name_parts(lines):
    """Turns "3 white rum" into "3 parts white rum", but leaves "1 sugar cube" and "1 tsp sugar" alone."""
    out = []
    for line, pour in zip(lines["Parts"], poured(lines)):
        number, unit, rest = amount(line)
        if pour and number is not None and not unit and not COUNTED.match(rest):
            line = f"{line[:len(line) - len(rest)].strip()} {'part' if number <= 1 else 'parts'} {rest}"
        out.append(line)
    return out


def disagreements(lines):
    """Columns that are different drinks. Rounding, like 20 ml for 3/4 oz, is fine."""
    out = []
    names = list(lines)
    for i, first in enumerate(names):
        for second in names[i + 1:]:
            pairs = [(amount(a), amount(b)) for a, b in zip(lines[first], lines[second])]
            # 5 ml of syrup next to parts is as much as it says, and not a proportion.
            fixed = "Parts" in (first, second)
            ratios = [a[0] / b[0] for a, b in pairs if a[1] and b[1] and a[0] and b[0] and not (fixed and a[1] == b[1])]
            if ratios and max(ratios) / min(ratios) > 1.2:
                out.append(f"{first} and {second} have different proportions")
    # An ounce is about 30 ml, though some drinks have it as 25.
    for ml, oz in zip(lines.get("Metric", []), lines.get("Imperial", [])):
        (many, metric, name), (few, imperial, _) = amount(ml), amount(oz)
        if (metric, imperial) == ("ml", "oz") and not 24 <= many / few <= 36:
            out.append(f"{ml} isn't {oz}")
    return out


def read(path):
    with open(path, encoding="utf-8-sig", newline="") as file:
        rows = list(csv.DictReader(file))
    return [{HEADERS.get((k or "").strip().title(), (k or "").strip().title()): (v or "").replace("\r\n", "\n").strip() for k, v in row.items() if isinstance(v, str)} for row in rows]


def main():
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    rows = [row for row in read(sys.argv[1]) if any(row.values())]
    old = {key(row["Name"]): row for row in read(APP)}

    problems, warnings, seen, recipes = [], [], set(), []
    unknown = sorted({column for row in rows for column in row if column and column not in COLUMNS})
    if unknown:
        problems.append(f"columns the app doesn't have: {', '.join(unknown)}")
    for number, row in enumerate(rows, start=1):
        name = row.get("Name", "")
        label = name or f"Recipe {number}"
        wanted = row.get("Category", "").lower()
        category = ALSO.get(wanted) or next((c for c in CATEGORIES + NARROWER + WINES if c.lower() == wanted), None)
        if not name:
            problems.append(f"{label}: no name")
        if key(name) in seen:
            problems.append(f"{label}: in the file twice")
        if category is None:
            problems.append(f"{label}: category “{row.get('Category', '')}” isn't one of {', '.join(CATEGORIES + NARROWER)}, or a wine: {', '.join(WINES)}")
        lines = {units: row[units].split("\n") for units in UNITS if row.get(units)}
        if not lines:
            problems.append(f"{label}: no ingredients in Metric, Imperial or Parts")
        if len({len(written) for written in lines.values()}) > 1:
            counts = ", ".join(f"{len(written)} in {units}" for units, written in lines.items())
            problems.append(f"{label}: the columns don't have the same number of ingredients ({counts})")
        elif "Parts" in lines and len(lines) > 1:
            lines["Parts"] = name_parts(lines)
            row["Parts"] = "\n".join(lines["Parts"])
        warnings += [f"{label}: {problem}" for problem in disagreements(lines)]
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
    for warning in warnings:
        print(f"Check {warning}")


if __name__ == "__main__":
    main()
