# Security

If you find a security problem in Barkeep, please report it privately: go to the **Security** tab and choose **Report a vulnerability**.

Issues with Light's SDK go to Light.

## What Barkeep does with your data

- Your collection, wishlist, notes, bookmarks and own recipes are stored only on the phone, in Barkeep's private storage, plus a CSV copy of the collection (no recipes) that you can download through Light's Tool Manager.
- When you scan or type a barcode, Barkeep sends it over HTTPS to Open Food Facts (openfoodfacts.org), and to UPCitemdb (upcitemdb.com) if they don't know it.
- Nothing else is sent anywhere. Recipes and the list of known bottles come with the app.
- If you turn on Barkeep in LightOS's Backups, that CSV is copied to the cloud storage you picked there.
