# Sponsor read detection

The optional **Skip sponsor reads** patch uses the existing **Skip promo lines** switch, caption reader and Undo action. Keep the Promo words list empty to try the detector on its own. Explicit rules in that list still take priority. Turning off Skip promo lines disables both. Without the patch, Hushfeed keeps its previous word-list behavior.

The detector scores up to three consecutive English or Russian captions at a time. It can bridge a short product description between two separately identified parts of a promotion. Negative or explanatory language suppresses automatic matches. A nearby warning also protects a quoted pitch. The detector cannot establish whether a creator was paid.

The 156 sentences in `train.tsv` are synthetic. Each row has a language, a binary label (1 means skip) and text. The model uses a regularized linear score quantized in sixteenths. The cutoff of 18 controls how much evidence a skip needs. No real-world accuracy estimate is available. Slang, quotations and transcription errors can lead to incorrect skips.

To reproduce the ten coefficients, run these commands from the repository root with its JDK.

```sh
javac -encoding UTF-8 -d build/sponsor-fit extensions/tiktok/src/main/java/app/morphe/extension/tiktok/captions/SponsorClassifier.java tools/sponsor-reads/FitSponsorReads.java
java -cp build/sponsor-fit app.morphe.extension.tiktok.captions.FitSponsorReads
```

Compare the numbers to `SponsorClassifier.WEIGHTS`. Only the feature checks and quantized score ship with the extension. The data and training program stay out of the bundle.
