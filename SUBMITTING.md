# Submitting to Light

Light builds tools from a public GitHub repo and reviews them before they go in the Tool Library. Their steps are in [README.md](README.md#submitting-your-tool). This is our checklist.

## Before submitting

- [ ] Everything is merged into `main` and the Tool check is green
- [ ] Light's latest SDK is merged in ([DEVELOPING.md](DEVELOPING.md#updating-lights-sdk))
- [ ] It builds from only the files Light's server takes ([DEVELOPING.md](DEVELOPING.md#lights-rules)), with the SDK that `sdkVersion` in `gradle.properties` names
- [ ] Tried the release APK on a phone: scanning a few real bottles, one nobody knows, typing a name, opening and finishing, wishlist, a recipe in all three units, search with a typo, the dial on a bottle, a rating and a recipe, offline
- [ ] Tool Manager: collection.csv downloads, and an uploaded CSV imports
- [ ] Checked both screen sizes
- [ ] Raised `versionCode` in `tool/lighttool.toml` and updated `versionName`
- [ ] `id` is `com.zachgrosser.barkeep` and `serverPackage` is `com.lightos`
- [ ] Settings still describes what Barkeep sends and stores
- [ ] Fits Light's [Tool Guidelines](TOOL_GUIDELINES.md)

## On Light's dashboard

1. At [dashboard.thelightphone.com](https://dashboard.thelightphone.com), turn on developer mode under Settings → Account → Developer Account.
2. Manage Custom Tools → Submit New Tool, with `https://github.com/zachgrosser/light-phone-barkeep`.
3. Add a screenshot or two from the emulator.
4. Submit a build with a tag made on `main`:
   ```bash
   git tag barkeep-v1.0.0 && git push origin barkeep-v1.0.0
   ```
5. If the build fails, the dashboard shows why. Once it works, Light reviews it and emails feedback. Questions go to tools@thelightphone.com.

## Listing text

> Catalog your home bar and find great cocktail recipes, all in one tool.

If there's room for more:

> Scan a bottle or type its name to add it, then keep track of how much is left, with your own tasting notes and ratings. Barkeep shows which cocktails you can make with what you have, in parts, milliliters or ounces, and you can write down your own. Your collection stays on your phone, and you can export it as a CSV. No ads or tracking.
