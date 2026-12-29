/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 *
 * Based on max-chad's pull request #853.
 */
package app.morphe.extension.tiktok.captions;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Refits SponsorClassifier's weights from the labeled lines in the extension's test resources,
 * with nothing but the JDK. From the repo root:
 *
 * <pre>
 * javac -d build/fit-sponsor-reads scripts/FitSponsorReads.java \
 *     extensions/tiktok/src/main/java/app/morphe/extension/tiktok/captions/SponsorClassifier.java
 * java -cp build/fit-sponsor-reads app.morphe.extension.tiktok.captions.FitSponsorReads
 * </pre>
 *
 * It prints the ten weights for SponsorClassifier.WEIGHTS, scaled by 16. The lines are written for
 * the purpose, so they test the distinction the signals draw, not how often TikTok's captions hit it.
 * SponsorReadsTest checks the result against these lines and against checks.tsv, which this never reads.
 */
public final class FitSponsorReads {
    private static final String EXAMPLES = "extensions/tiktok/src/test/resources/sponsor-reads/examples.tsv";

    public static void main(String[] args) throws Exception {
        String path = args.length > 0 ? args[0] : EXAMPLES;
        List<int[]> inputs = new ArrayList<>();
        List<Integer> labels = new ArrayList<>();
        for (String line : Files.readAllLines(Paths.get(path), StandardCharsets.UTF_8)) {
            if (line.trim().isEmpty() || line.startsWith("#")) continue;
            // language TAB label TAB text
            String[] fields = line.split("\t", 3);
            int label = Integer.parseInt(fields[1]);
            if (label != 0 && label != 1) throw new IllegalArgumentException(line);
            int mask = SponsorClassifier.features(SponsorClassifier.normalize(fields[2]));
            int[] x = new int[10];
            x[0] = 1;
            for (int i = 1; i <= 8; i++) x[i] = mask >> (i - 1) & 1;
            // A code or link together with a benefit, as SponsorClassifier.score adds it.
            x[9] = x[2] * x[3];
            inputs.add(x);
            labels.add(label);
        }
        // Batch logistic regression with L2 on everything but the bias.
        double[] weights = new double[10];
        for (int step = 0; step < 500; step++) {
            double[] gradient = new double[weights.length];
            for (int i = 1; i < weights.length; i++) gradient[i] = 0.3 * weights[i];
            for (int row = 0; row < inputs.size(); row++) {
                int[] x = inputs.get(row);
                double sum = 0;
                for (int i = 0; i < weights.length; i++) sum += weights[i] * x[i];
                double residual = 1.0 / (1.0 + StrictMath.exp(-sum)) - labels.get(row);
                for (int i = 0; i < weights.length; i++) gradient[i] += residual * x[i];
            }
            for (int i = 0; i < weights.length; i++) weights[i] -= 0.025 * gradient[i];
        }
        int[] quantized = new int[weights.length];
        for (int i = 0; i < weights.length; i++) {
            quantized[i] = (int) Math.round(weights[i] * 16);
            if (Math.abs(quantized[i]) > 127) throw new ArithmeticException("weight " + i + " doesn't fit a byte");
        }
        System.out.println(inputs.size() + " examples, weights " + Arrays.toString(quantized));
    }
}
