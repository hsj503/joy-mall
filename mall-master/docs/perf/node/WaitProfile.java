import jdk.jfr.consumer.RecordedEvent;
import jdk.jfr.consumer.RecordedFrame;
import jdk.jfr.consumer.RecordingFile;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/** JDK 17 source launcher. Summarize only local preconnected first-burst time windows. */
public class WaitProfile {
    private static final Set<String> TYPES = Set.of(
            "jdk.JavaMonitorEnter", "jdk.JavaMonitorWait", "jdk.ThreadPark", "jdk.SocketRead", "jdk.FileWrite");
    record Window(int activity, long start, long end) {}
    static class Totals {
        long count;
        long nanos;
        long maxNanos;
        long maxStart;
    }

    private static String category(RecordedEvent event) {
        if (event.getStackTrace() == null) return null;
        String thread = event.getThread().getJavaName();
        if (thread.startsWith("AMQP Connection ") && event.getEventType().getName().equals("jdk.SocketRead")) {
            return "amqp_read";
        }
        if (thread.startsWith("rabbitConnectionFactory")) {
            return event.getStackTrace().getFrames().stream().anyMatch(frame ->
                    frame.isJavaFrame() && frame.getMethod().getName().equals("waitForConfirms"))
                    ? "channel_confirm" : null;
        }
        if (thread.contains("RabbitListenerEndpointContainer")) {
            return event.getStackTrace().getFrames().stream().anyMatch(frame ->
                    frame.isJavaFrame() && frame.getMethod().getType().getName().startsWith("ch.qos.logback."))
                    ? "consumer_log" : null;
        }
        if (!thread.startsWith("http-nio-")) return null;
        boolean redis = false;
        boolean application = false;
        boolean logging = false;
        for (RecordedFrame frame : event.getStackTrace().getFrames()) {
            if (!frame.isJavaFrame()) continue;
            String type = frame.getMethod().getType().getName();
            if (type.startsWith("ch.qos.logback.")) logging = true;
            if (logging) {
                if (type.endsWith(".JwtAuthenticationTokenFilter")) return "log_auth";
                if (type.startsWith("com.macro.mall.")) return "log_other";
                continue;
            }
            if (type.startsWith("com.mysql.")) return "mysql";
            if (type.startsWith("com.alibaba.druid.pool.DruidDataSource")) return "db_pool";
            if (type.startsWith("io.lettuce.") || type.startsWith("org.springframework.data.redis.")) {
                redis = true;
            }
            if (type.startsWith("com.macro.mall.")) {
                application = true;
                if (type.endsWith(".SeckillPublisher")) return "publish";
                if (type.endsWith(".JwtTokenUtil")) return "jwt";
                if (redis) {
                    if (type.endsWith(".RateLimitAspect")) return "redis_rate";
                    if (type.endsWith(".IdempotentAspect")) return "redis_idem";
                    if (type.endsWith(".SeckillServiceImpl")) return "redis_stock";
                    if (type.endsWith(".UmsMemberCacheServiceImpl")) return "redis_member";
                }
            }
        }
        if (logging) return "log_other";
        if (redis) return "redis_other";
        return application ? "other" : null;
    }

    public static void main(String[] args) throws Exception {
        if (args.length < 2) throw new IllegalArgumentException("recording.jfr id:startMillis:elapsedMillis ...");
        List<Window> windows = new ArrayList<>();
        for (int i = 1; i < args.length; i++) {
            String[] fields = args[i].split(":");
            long start = Long.parseLong(fields[1]) * 1_000_000L;
            long duration = Math.round(Double.parseDouble(fields[2]) * 1_000_000);
            windows.add(new Window(Integer.parseInt(fields[0]), start, start + duration));
        }
        Map<String, Totals> totals = new TreeMap<>();
        try (var recording = new RecordingFile(Path.of(args[0]))) {
            while (recording.hasMoreEvents()) {
                RecordedEvent event = recording.readEvent();
                String type = event.getEventType().getName();
                boolean gc = type.equals("jdk.GCPhasePause");
                if (!gc && !TYPES.contains(type)) continue;
                var time = event.getStartTime();
                long start = time.getEpochSecond() * 1_000_000_000L + time.getNano();
                long end = start + event.getDuration().toNanos();
                for (var w : windows) {
                    long overlap = Math.min(end, w.end()) - Math.max(start, w.start());
                    if (overlap <= 0) continue;
                    if (!gc && (event.getThread() == null || event.getThread().getJavaName() == null)) continue;
                    String segment = gc ? "gc" : category(event);
                    if (segment == null) continue;
                    String key = w.activity() + "\t" + segment + "\t" + type;
                    var t = totals.computeIfAbsent(key, k -> new Totals());
                    t.count++;
                    t.nanos += overlap;
                    if (overlap > t.maxNanos) {
                        t.maxNanos = overlap;
                        t.maxStart = Math.max(0, start - w.start());
                    }
                }
            }
        }
        if (totals.isEmpty()) throw new IllegalStateException("No matching events in the requested windows");
        System.out.println("activity\tsegment\tevent\tcount\ttotal_ms\tmax_ms\tmax_start_offset_ms");
        totals.forEach((k, v) -> System.out.printf(Locale.ROOT, "%s\t%d\t%.3f\t%.3f\t%.3f%n",
                k, v.count, v.nanos / 1e6, v.maxNanos / 1e6, v.maxStart / 1e6));
    }
}
