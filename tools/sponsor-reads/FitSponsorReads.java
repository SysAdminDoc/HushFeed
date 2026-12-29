/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.captions;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;

/**
 * Refit the small caption classifier without Android, network access or external libraries.
 * From the project root, compile this file and SponsorClassifier.java into a scratch directory,
 * then run app.morphe.extension.tiktok.captions.FitSponsorReads from that directory's classpath.
 * The labelled sentences are synthetic. They test the intended distinction, not real-world accuracy.
 */
public final class FitSponsorReads {
    private record Row(int[] input, int label) {}

    public static void main(String[] args) throws Exception {
        var rows = new ArrayList<Row>();
        for (String line : Files.readAllLines(Path.of("tools/sponsor-reads/train.tsv"))) {
            String[] fields = line.split("\t", 3);
            int label = Integer.parseInt(fields[1]);
            if (label != 0 && label != 1) throw new IllegalArgumentException(line);
            int mask = SponsorClassifier.features(SponsorClassifier.normalize(fields[2]));
            int[] x = new int[10];
            x[0] = 1;
            for (int i = 1; i <= 8; i++) x[i] = mask >> (i - 1) & 1;
            x[9] = x[2] * x[3];
            rows.add(new Row(x, label));
        }
        // Batch logistic loss with L2 regularization, leaving the intercept unpenalized.
        double[] weights = new double[10];
        for (int step = 0; step < 500; step++) {
            double[] gradient = new double[weights.length];
            for (int i = 1; i < weights.length; i++) gradient[i] = 0.3 * weights[i];
            for (Row row : rows) {
                double sum = 0;
                for (int i = 0; i < weights.length; i++) sum += weights[i] * row.input[i];
                double residual = 1.0 / (1.0 + StrictMath.exp(-sum)) - row.label;
                for (int i = 0; i < weights.length; i++) gradient[i] += residual * row.input[i];
            }
            for (int i = 0; i < weights.length; i++) weights[i] -= 0.025 * gradient[i];
        }
        int[] quantized = Arrays.stream(weights).mapToInt(w -> (int) Math.round(w * 16)).toArray();
        for (int w : quantized) if (Math.abs(w) > 127) throw new ArithmeticException("int8 overflow");
        System.out.println(rows.size() + " examples, coefficients " + Arrays.toString(quantized));
    }
}
