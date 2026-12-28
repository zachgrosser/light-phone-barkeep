# Barkeep

Barkeep is a home bar for the Light Phone. **Collections** keeps track of the bottles you have, and **Recipes** is a book of cocktails that knows which of those bottles each one uses.

Scan a bottle's barcode or type its name, and add what you like: how it tastes, what you paid, when you opened it. Every bottle lists the cocktails it's in, and every recipe shows what you have for it, in parts, milliliters or ounces.

Your collection stays on the phone. Barkeep only goes online to look up barcodes ([Open Food Facts](https://world.openfoodfacts.org), then [UPCitemdb](https://www.upcitemdb.com)) and to fetch new recipes from this repo. No ads, no tracking.

More on how it works: [tool/README.md](../tool/README.md)

## Getting started

- [DEVELOPING.md](../DEVELOPING.md): set up Android Studio and Light's emulator, run the tests
- [CONTRIBUTING.md](CONTRIBUTING.md): how to help
- [COLLABORATING.md](../COLLABORATING.md): branches, pull requests, forks
- [SUBMITTING.md](../SUBMITTING.md): sending a release to Light

## About this repo

This is a copy of [Light's SDK](https://github.com/lightphone/light-sdk) with Barkeep added in `tool/`. We only edit `tool/`, `scripts/`, `.github/` and our own guides. Everything else is Light's and gets updated from their repo, so please leave it alone.

Barkeep started from [Shelf](https://github.com/zachgrosser/light-phone-shelf), our catalog for books, music and films.

## License

Barkeep is MIT licensed ([tool/LICENSE](../tool/LICENSE)). Light's SDK is also MIT.

Bottle names come from Open Food Facts, under the [Open Database License](https://opendatacommons.org/licenses/odbl/1-0/), and UPCitemdb. Barkeep isn't affiliated with them or with Light.
