# Barkeep

A home bar for the Light Phone III: the bottles you have, and what to make with them.

## Using it

- **Home** has two tiles, Collections and Recipes. The gear opens Settings: the units recipes open in (metric, unless you change it), the currency for prices (the one for the phone's region, unless you change it), and how export, import and privacy work.
- **Collections** lists what you have by category, then alphabetically. The list icon (or the title) sorts it another way or shows only part of it. **Wishlist** and **Finished** are lists of their own, at the bottom. **Running low** is the one to sort by when you're restocking.
- **Add** with +: scan the barcode, type it, or type the name. A typed name is matched against the bottles Barkeep knows, whatever the spelling. For those it fills in what it can, like ABV, age, barrel and mash bill. For the rest it reads what it can out of the name: "Ridge Lytton Springs Zinfandel 2021" is a red from California, made of Zinfandel, vintage 2021. Agaves, whisky regions, beer styles and so on work the same way. You see it all before anything is added. If you already have the bottle, it offers to add another one to it.
- **A bottle's screen** shows how full it is, what you've filled in and the cocktails it's in. Turn the dial on the side of the phone, or drag on the drawing, as you pour. The first turn opens the bottle and notes the date, and turning straight back closes it again. Once it's empty, **Finished it** appears at the bottom. The pencil opens everything else: how many you have, a rating from 1 to 10, tasting notes with words to tap, the details for its category, and any you add yourself. **Serve as** marks an aperitif or digestif, so searching for either finds them in any category. A finished bottle stays, and tapping **Would buy again** on it says whether you liked it enough. Nothing is deleted unless you do it, with **Delete this bottle** at the end of what the pencil opens.
- **Recipes** works the same way, with bookmarked ones on top as well as in their usual place. It can also show just what you **can make now**, or what's **one bottle short**.
- **A recipe's screen** can be switched at the bottom between parts (#), metric (ml) and imperial (⅓). Ingredients are on the left and amounts on the right. Tap an ingredient to see the bottles you have for it. The bookmark at the top saves it, and the dial scrolls when your hands are wet.
- **Search** copes with typos. In recipes it knows families, so "citrus" finds lemon, lime, grapefruit and orange. Drinks that only mention a word in the instructions, like an orange peel, come last.

## Categories

| Category | Styles offered |
|---|---|
| Bitters | Aromatic, Orange, Creole, Chocolate, Celery |
| Brandy | Cognac, Armagnac, Apple Brandy, Calvados, Pisco |
| Gin | London Dry, Old Tom, Plymouth, Navy Strength, Contemporary, Genever, Sloe |
| Liqueurs | Amaro, Orange, Maraschino, Herbal, Elderflower, Coffee, Amaretto, Cream, Fruit |
| Malt | Lager, Ale, Stout, Malt Liquor |
| Mezcal | Mezcal, and Blanco, Reposado and Añejo Tequila |
| Rum | White, Gold, Aged, Dark, Jamaican, Demerara, Overproof, Agricole, Spiced, Cachaça |
| Vodka | Potato, Grain, Fruit, Other |
| Whisky | Bourbon, Rye, Tennessee, American Single Malt, Single Malt Scotch, Blended Scotch, Irish Whiskey, Japanese, Canadian |
| Wine | Red, White, Orange, Rosé, Sparkling, Dessert, Fortified, Aromatized |
| Other | Absinthe, Pastis, Aquavit, Sake |

You can type your own style too. Wine also has a **Type**, because recipes need to tell a sweet vermouth from a dry one.

## Your own recipes

Tap **+** in Recipes, give it a name, and type the ingredients with one on each line (`60 ml gin`). Units are converted, the category goes by the first bottle in it unless you pick one, and it shows up everywhere the others do. **Your own**, behind the list button, has just yours. To change or remove one, open it and tap **Edit recipe** at the bottom.

They're only kept on the phone. The Tool Manager has the collection and no recipes.

## Adding recipes to the app

Recipes live in [`src/main/assets/recipes.csv`](src/main/assets/recipes.csv), one per row:

| Column | |
|---|---|
| Name | Up to 24 letters go at the top of the screen, and longer ones go under it. Keep it the same once it's published: bookmarks and notes go by name |
| Category | One of the categories above, or Cachaça, Cognac, Shot, Tequila or a style of wine, like Sparkling, which get their own heading |
| Parts, Imperial, Metric | The whole ingredient list in each, one per line and in the same order: `22.5 ml lime juice`, `2 dashes orange bitters`, `soda water (to top)`. Write `bourbon or rye` when either works, and `(optional)` when it can be left out |
| Instructions, Substitutions, Background, Glass, Ice, Garnish, Source | Leave empty what you don't need, and it isn't shown |
| Tags | Separated by commas, for search |
| Added | Filled in by the script |

For one drink, the app shows each list just as it's written. Leave one or two of them empty and they're converted from another: ounces, milliliters, centiliters and parts change, and everything else (dashes, barspoons, leaves) stays the same.

```bash
scripts/recipes.py ~/Downloads/recipes.csv
./gradlew :tool:testDebugUnitTest -DlightSdk.toolOnly=true
```

The script takes the whole sheet, checks it and says what's new, changed or removed. It also accepts Steps for Instructions, headings like Ingredients (Metric), and parts without the word (`3 white rum`), and points out columns whose proportions don't match. The tests fail if an ingredient isn't in [`ingredients.csv`](src/main/assets/ingredients.csv), so add it there:

| Column | |
|---|---|
| Ingredient, Also | Its name and other names, separated by `;` |
| Bottle | The categories it's found in. Empty for juice, sugar and the like |
| Matches | Words a bottle needs in its name, style, type, producer or place. `;` separates alternatives, and `-word` rules a bottle out. Empty means any bottle in the category |
| Groups | Families it's found under in search |

New recipes reach phones with the next version of the app. The app starts each ingredient with a capital, so write them as you would in a sentence: `60 ml bourbon`, `2 dashes Angostura bitters`.

## Adding bottles

[`src/main/assets/bottles.csv`](src/main/assets/bottles.csv) has about 400 common bottles, so that a name or barcode fills in more than the free databases know. They come from general knowledge rather than a database, and haven't all been checked against a label, so corrections are welcome. Strengths are the US ones where they differ, and are left empty when they change with every batch. What a label or barcode says always wins.

| Column | |
|---|---|
| Name, Also | What it's called and other names, separated by `;` |
| Category, Style, Type | As in the table above |
| Producer, Country, Region, Barrel, Mash bill, Serve as | Leave empty what isn't known or published |
| ABV | A percentage. A proof works too (`90 proof`) and is halved |
| Age | In years, just the number |

[`producers.csv`](src/main/assets/producers.csv) covers everything else a producer makes.

[`labels.csv`](src/main/assets/labels.csv) has the words that mean something on any label: grapes, agaves, places, and ways of making things. Each belongs to a category, and says what it knows about style, type, what it's made of, region and country.

In both, `no` under **Alone** is for ordinary words, like Ridge or Orange. They only count once the rest of the name says what kind of drink it is.

## Where things are

| File | What it does |
|---|---|
| `Models.kt` | Categories and bottles |
| `Sorting.kt` | The orders and views of both lists |
| `Units.kt` | Reading ingredient lines, converting and scaling them |
| `Recipes.kt` | Reading the recipes, matching ingredients to bottles, searching |
| `RecipeLibrary.kt` | The recipes that came with the app |
| `OwnRecipes.kt`, `EditRecipeScreen.kt` | The ones the owner writes |
| `BottleName.kt` | Reading a bottle's details out of its name, with `producers.csv` and `bottles.csv` |
| `Labels.kt` | Grapes, places and styles in a name, with `labels.csv` |
| `Values.kt` | Volumes, prices and currencies |
| `Dial.kt` | The dial on the side of the phone |
| `Drawings.kt`, `Bookmark.kt` | The bottle and the other drawings |
| `Flavors.kt` | The words offered for tasting notes |
| `Web.kt` | Looking up barcodes |
| `Csv.kt` | Reading and writing CSVs |
| `BarStore.kt` | Everything you enter, saved as one JSON file |
| `CollectionFiles.kt`, `BarkeepEntryPoint.kt` | The Tool Manager folders |
| `*Screen.kt` | The screens, starting at `HomeScreen.kt`. `BarkeepPreviews.kt` shows them at both screen sizes |

## Requests

- `GET https://world.openfoodfacts.org/api/v2/product/<barcode>.json` for a barcode. It knows many spirits by name, and the strength of some.
- `GET https://api.upcitemdb.com/prod/trial/lookup?upc=<barcode>` when that finds nothing. The free plan allows about 100 lookups a day per internet connection.

Nothing else goes online. A strength given as proof is saved as ABV. Open Food Facts' own search needs an account, and no free source we found has barrels, mash bills or tasting notes, which is why there's a list in the app.

## The CSV

The Collection folder in the Tool Manager has `collection.csv`:

```
id,name,category,style,producer,country,region,abv,volume (ml),unopened,open,opened on,finished on,would buy again,left,wishlist,year purchased,price,place,rating,nose,palate,finish,notes,barcode
```

followed by a column for each detail in use, like Age or Barrel. Left is how much is in the open bottle, as a percentage, and ratings are out of 10. An import needs a **Name** column and the rest are optional. A row updates the bottle with the same id, barcode, or name and category, and otherwise adds one. Only columns in the file change, columns Barkeep doesn't know become details, and nothing is ever removed. A file without a Name column is renamed `… (not imported).csv`.

## Data

Everything is in `files/bar.json` in the tool's private storage. If it can't be read, it's renamed `bar-unreadable-<time>.json` rather than overwritten. The Tool Manager folders are `files/shared/collection` (read only, and backed up if you turn Barkeep on in Settings → Backups → Sources) and `files/shared/import`. Bookmarks and recipe notes aren't in the CSV.
