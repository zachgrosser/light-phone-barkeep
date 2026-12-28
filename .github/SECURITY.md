# Security

If you find a security problem in Barkeep, please report it privately: go to the **Security** tab and choose **Report a vulnerability**.

Issues with Light's SDK go to Light.

## What Barkeep does with your data

- Your collection, wishlist, notes and bookmarks are stored only on the phone, in Barkeep's private storage, plus the CSV copy you can download through Light's Tool Manager.
- When you scan or type a barcode, Barkeep sends it over HTTPS to Open Food Facts (openfoodfacts.org), and to UPCitemdb (upcitemdb.com) if they don't know it.
- At most once a day, when you open Recipes, it downloads the recipe list from this repo on GitHub. Nothing else is sent anywhere.
- If you turn on Barkeep in LightOS's Backups, that CSV is copied to the cloud storage you picked there.
