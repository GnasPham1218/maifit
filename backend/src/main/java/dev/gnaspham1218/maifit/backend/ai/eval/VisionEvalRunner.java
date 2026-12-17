package dev.gnaspham1218.maifit.backend.ai.eval;

import dev.gnaspham1218.maifit.backend.ai.dto.TokenUsage;
import dev.gnaspham1218.maifit.backend.ai.eval.VisionEvalImages.Mode;
import dev.gnaspham1218.maifit.backend.ai.eval.VisionEvalScorer.Guess;
import dev.gnaspham1218.maifit.backend.ai.eval.VisionEvalScorer.Line;
import dev.gnaspham1218.maifit.backend.ai.eval.VisionEvalScorer.PhotoResult;
import dev.gnaspham1218.maifit.backend.ai.eval.VisionEvalScorer.Totals;
import dev.gnaspham1218.maifit.backend.ai.service.FoodVisionModel;
import dev.gnaspham1218.maifit.backend.food.entity.Food;
import dev.gnaspham1218.maifit.backend.food.repository.FoodRepository;
import dev.gnaspham1218.maifit.backend.food.service.FoodMatcher;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.util.MimeType;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/**
 * Measures photo recognition on the weighed meals of tools/vision-eval with the app's own prompt, model and
 * food matching, prints the report and exits. No quota is used and nothing is written to the database.
 *   ./mvnw spring-boot:run -Dspring-boot.run.profiles=vision-eval
 * Use the "dev" photos while changing the prompt. Use "test" only once the prompt is final: tuning on its
 * result would make the number meaningless.
 */
@Component
@Profile("vision-eval")
public class VisionEvalRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(VisionEvalRunner.class);

    private static final MimeType JPEG = MimeType.valueOf("image/jpeg");
    private static final String RICE = "Gạo tẻ";
    private static final double ALWAYS_RICE_GRAMS = 320; // about the median of the set
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");

    /** One model call that worked. */
    private record Call(VisionEvalPhoto photo, Mode mode, int run, PhotoResult result) {}

    private final ApplicationContext context;
    private final FoodVisionModel model;
    private final FoodMatcher matcher;
    private final FoodRepository foods;
    private final Path dir;
    private final String split;
    private final List<Mode> modes;
    private final int runs;
    private final int limit;
    private final Duration pause;

    public VisionEvalRunner(ApplicationContext context, FoodVisionModel model, FoodMatcher matcher,
                            FoodRepository foods,
                            @Value("${app.vision-eval.dir}") String dir,
                            @Value("${app.vision-eval.split}") String split,
                            @Value("${app.vision-eval.modes}") List<Mode> modes,
                            @Value("${app.vision-eval.runs}") int runs,
                            @Value("${app.vision-eval.limit}") int limit,
                            @Value("${app.vision-eval.pause}") Duration pause) {
        this.context = context;
        this.model = model;
        this.matcher = matcher;
        this.foods = foods;
        this.dir = Path.of(dir);
        this.split = split;
        this.modes = modes;
        this.runs = runs;
        this.limit = limit;
        this.pause = pause;
    }

    @Override
    public void run(ApplicationArguments args) throws IOException {
        List<VisionEvalPhoto> photos = VisionEvalFiles.photos(Files.readString(dir.resolve("photos.csv"))).stream()
                .filter(p -> p.split().equals(split))
                .limit(limit > 0 ? limit : Long.MAX_VALUE)
                .toList();
        if (photos.isEmpty()) throw new IllegalArgumentException("No photo has split \"" + split + "\" (dev or test)");
        Map<String, List<VisionEvalLabel>> labels = VisionEvalFiles.labels(Files.readString(dir.resolve("labels.csv")))
                .stream().collect(Collectors.groupingBy(VisionEvalLabel::photo));
        Map<String, Set<String>> accepted =
                VisionEvalFiles.acceptedNames(Files.readString(dir.resolve("accepted_names.csv")));
        List<Food> catalog = foods.findAllByOrderByNameAscPreparationAsc();

        int planned = photos.size() * modes.size() * runs;
        log.info("Vision eval: {} {} photos x {} x {} runs = {} calls, about {} min", photos.size(), split, modes,
                runs, planned, Math.max(1, Math.round(planned * (pause.toMillis() + 2500) / 60_000.0)));

        List<Call> calls = new ArrayList<>();
        long input = 0;
        long output = 0;
        int done = 0;
        int failed = 0;
        // Round by round: if the daily limit of a free key stops the run, every photo still has some results
        for (int run = 1; run <= runs; run++) {
            for (VisionEvalPhoto photo : photos) {
                byte[] original = Files.readAllBytes(dir.resolve("photo").resolve(photo.file()));
                for (Mode mode : modes) {
                    if (done++ > 0) pause();
                    byte[] image = VisionEvalImages.prepare(original, photo, mode);
                    try {
                        FoodVisionModel.Reply reply = model.ask(image, JPEG);
                        TokenUsage usage = reply.usage();
                        input += usage.input();
                        output += usage.output();
                        PhotoResult result = VisionEvalScorer.score(labels.getOrDefault(photo.file(), List.of()),
                                guesses(model.parse(reply), catalog), accepted);
                        calls.add(new Call(photo, mode, run, result));
                        log.info("[{}/{}] {} {} run {}: {}", done, planned, photo.file(), mode, run, brief(result));
                    } catch (RuntimeException e) {
                        failed++;
                        log.warn("[{}/{}] {} {} run {}: failed: {}", done, planned, photo.file(), mode, run, e.getMessage());
                    }
                }
            }
        }

        if (!calls.isEmpty()) {
            StringBuilder report = new StringBuilder();
            for (Mode mode : modes) report(report, mode, calls.stream().filter(c -> c.mode() == mode).toList());
            log.info("Vision eval report ({} photos){}", split, report);
            log.info("This report and every answer are saved in {}", save(calls, report));
        }
        log.info("Calls: {} worked, {} failed. Tokens: {} in, {} out", calls.size(), failed, input, output);

        int exitCode = calls.isEmpty() || failed > planned / 10 ? 1 : 0;
        System.exit(SpringApplication.exit(context, () -> exitCode));
    }

    private List<Guess> guesses(List<FoodVisionModel.AiItem> items, List<Food> catalog) {
        List<Guess> guesses = new ArrayList<>();
        for (FoodVisionModel.AiItem item : items) {
            if (item == null || item.name() == null || item.name().isBlank() || item.grams() == null) continue;
            if (!(item.grams() > 0) || item.grams().isInfinite()) continue;
            String name = item.name().strip();
            // Only the food name is scored here; every preparation of a food has the same name
            String tableName = matcher.match(name, null, catalog).map(m -> m.food().getName()).orElse(null);
            guesses.add(new Guess(name, tableName, item.grams()));
        }
        return guesses;
    }

    private static String brief(PhotoResult result) {
        String lines = result.lines().stream()
                .map(l -> l.label().title() + " " + grams(l.label().grams()) + " -> "
                        + (l.found() ? grams(l.guessGrams()) : "missed") + (l.label().includesBone() ? " (bone)" : ""))
                .collect(Collectors.joining(" | "));
        String extras = result.extras().stream().map(g -> g.aiName() + " " + grams(g.grams()))
                .collect(Collectors.joining(", "));
        return lines + (extras.isEmpty() ? "" : " | extra: " + extras);
    }

    private static void report(StringBuilder out, Mode mode, List<Call> calls) {
        if (calls.isEmpty()) return;
        List<Line> all = lines(calls, c -> true);
        Totals total = VisionEvalScorer.totals(all);
        line(out, "");
        line(out, "===== %s (%d answers) =====", mode == Mode.CROP ? "SQUARE CROP" : "FULL PHOTO", calls.size());
        line(out, "Foods found:  %s (%d of %d)", percent(total.foundRate()), total.found(), total.weighed());
        line(out, "Gram error:   %s   bias: %s   (sum of errors / true grams, found foods without bones)",
                percent(total.error()), signed(total.bias()));

        List<Line> rice = all.stream().filter(l -> l.label().foods().equals(List.of(RICE))).toList();
        line(out, "Rice:         %s, always answering %s g would give %s", percent(VisionEvalScorer.totals(rice).error()),
                grams(ALWAYS_RICE_GRAMS), percent(VisionEvalScorer.constantGuess(rice, ALWAYS_RICE_GRAMS).error()));
        // The same few numbers over and over mean the model is not really looking at the portion
        line(out, "  rice answers: %s", rice.stream().filter(Line::found)
                .collect(Collectors.groupingBy(l -> Math.round(l.guessGrams()), TreeMap::new, Collectors.counting()))
                .entrySet().stream().map(e -> e.getKey() + " g x" + e.getValue()).collect(Collectors.joining(", ")));
        line(out, "Without rice: %s", percent(VisionEvalScorer.totals(
                all.stream().filter(l -> !l.label().foods().contains(RICE)).toList()).error()));
        line(out, "With a spoon, fork or chopsticks on the photo: %s, without: %s",
                percent(VisionEvalScorer.totals(lines(calls, c -> c.photo().hasUtensil())).error()),
                percent(VisionEvalScorer.totals(lines(calls, c -> !c.photo().hasUtensil())).error()));
        line(out, "Spread between runs: %s (largest - smallest answer / true grams)", percent(spread(calls)));

        line(out, "");
        line(out, "%-42s %6s %7s %7s %7s %7s", "Food", "found", "true g", "AI g", "error", "bias");
        Map<String, List<Line>> byFood = all.stream()
                .collect(Collectors.groupingBy(l -> l.label().title(), TreeMap::new, Collectors.toList()));
        byFood.entrySet().stream()
                .sorted(Comparator.comparingDouble(
                        (Map.Entry<String, List<Line>> e) -> -VisionEvalScorer.totals(e.getValue()).absoluteError()))
                .forEach(e -> {
                    Totals t = VisionEvalScorer.totals(e.getValue());
                    boolean grams = t.compared() > 0;
                    line(out, "%-42s %6s %7s %7s %7s %7s", e.getKey(), t.found() + "/" + t.weighed(),
                            grams ? grams(t.trueGrams() / t.compared()) : "-",
                            grams ? grams(t.guessGrams() / t.compared()) : "-",
                            grams ? percent(t.error()) : "-", grams ? signed(t.bias()) : "-");
                });

        Map<String, Integer> extras = new HashMap<>();
        calls.forEach(c -> c.result().extras().forEach(g -> extras.merge(VisionEvalScorer.normalize(g.aiName()), 1, Integer::sum)));
        line(out, "");
        line(out, "Reported but not weighed: %s", extras.isEmpty() ? "none" : extras.entrySet().stream()
                .sorted(Map.Entry.<String, Integer>comparingByValue().reversed().thenComparing(Map.Entry.comparingByKey()))
                .limit(15).map(e -> e.getKey() + " x" + e.getValue()).collect(Collectors.joining(", ")));
    }

    private static List<Line> lines(List<Call> calls, Predicate<Call> filter) {
        return calls.stream().filter(filter).flatMap(c -> c.result().lines().stream()).toList();
    }

    /** How much the answer moves when the same photo is sent again. */
    private static double spread(List<Call> calls) {
        Map<VisionEvalLabel, List<Double>> answers = new LinkedHashMap<>();
        for (Line line : lines(calls, c -> true)) {
            if (line.gramsCount()) answers.computeIfAbsent(line.label(), l -> new ArrayList<>()).add(line.guessGrams());
        }
        double range = 0;
        double weighed = 0;
        for (Map.Entry<VisionEvalLabel, List<Double>> e : answers.entrySet()) {
            if (e.getValue().size() < 2) continue;
            var stats = e.getValue().stream().mapToDouble(Double::doubleValue).summaryStatistics();
            range += stats.getMax() - stats.getMin();
            weighed += e.getKey().grams();
        }
        return weighed == 0 ? Double.NaN : range / weighed;
    }

    /** The report as .txt and one line per food as .csv, to compare two prompts later. */
    private Path save(List<Call> calls, CharSequence report) throws IOException {
        StringBuilder csv = new StringBuilder("mode,run,photo,food,true_grams,ai_grams,includes_bone,ai_name\n");
        for (Call call : calls) {
            String start = call.mode() + "," + call.run() + "," + call.photo().file() + ",";
            for (Line l : call.result().lines()) {
                csv.append(start).append(l.label().title()).append(',').append(l.label().grams()).append(',')
                        .append(l.found() ? grams(l.guessGrams()) : "").append(',').append(l.label().includesBone()).append(",\n");
            }
            for (Guess g : call.result().extras()) {
                csv.append(start).append(",,").append(grams(g.grams())).append(",,\"")
                        .append(g.aiName().replace("\"", "\"\"").replaceAll("\\s+", " ")).append("\"\n");
            }
        }
        Path folder = Files.createDirectories(dir.resolve("results"));
        String name = split + "-" + LocalDateTime.now().format(STAMP);
        // UTF-8 files: a Windows console may print the Vietnamese names wrong
        Files.writeString(folder.resolve(name + ".txt"), report);
        Files.writeString(folder.resolve(name + ".csv"), csv);
        return folder.resolve(name).toAbsolutePath().normalize();
    }

    /** Keeps a free-tier key under its requests per minute. */
    private void pause() {
        try {
            Thread.sleep(pause);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static void line(StringBuilder out, String format, Object... args) {
        out.append('\n').append(String.format(Locale.ROOT, format, args));
    }

    private static String grams(double value) {
        return String.format(Locale.ROOT, "%.0f", value);
    }

    private static String percent(double value) {
        return Double.isNaN(value) ? "-" : String.format(Locale.ROOT, "%.1f%%", value * 100);
    }

    private static String signed(double value) {
        return Double.isNaN(value) ? "-" : String.format(Locale.ROOT, "%+.1f%%", value * 100);
    }
}
