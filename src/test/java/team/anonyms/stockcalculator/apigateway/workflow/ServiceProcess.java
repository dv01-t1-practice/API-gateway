package team.anonyms.stockcalculator.apigateway.workflow;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

final class ServiceProcess implements AutoCloseable {
    private static final Pattern LISTENING = Pattern.compile("Listening on: (http://127[.]0[.]0[.]1:[0-9]+)");
    private final Process process;
    private final CompletableFuture<String> address = new CompletableFuture<>();

    ServiceProcess(Path service, Map<String, String> properties) throws IOException {
        Path jar = service.resolve("target/quarkus-app/quarkus-run.jar");
        if (!Files.isRegularFile(jar)) {
            throw new IllegalStateException("Run mvn package in " + service + " before GatewayWorkflowIT");
        }

        var command = new ArrayList<String>();
        command.add(ProcessHandle.current().info().command().orElseThrow());
        command.add("-Xmx384m");
        command.add("-XX:ActiveProcessorCount=3");
        command.add("-Dquarkus.http.host=127.0.0.1");
        command.add("-Dquarkus.http.port=0");
        command.add("-Dquarkus.log.console.color=false");
        properties.forEach((key, value) -> command.add("-D" + key + "=" + value));
        command.add("-jar");
        command.add(jar.toString());

        ProcessBuilder builder = new ProcessBuilder(command).directory(service.toFile()).redirectErrorStream(true);
        builder.environment().remove("MOEX_USERNAME");
        builder.environment().remove("MOEX_PASSWORD");
        process = builder.start();
        Thread.startVirtualThread(() -> readOutput(service.getFileName()));
    }

    private void readOutput(Path name) {
        try (var input = process.inputReader(StandardCharsets.UTF_8)) {
            for (String line; (line = input.readLine()) != null; ) {
                var match = LISTENING.matcher(line);
                if (match.find()) {
                    address.complete(match.group(1));
                }
                if (line.contains("ERROR") || line.contains("Caused by:")) {
                    System.err.println(name + " " + line);
                }
            }
            address.completeExceptionally(new IllegalStateException(name + " exited before startup"));
        } catch (IOException e) {
            address.completeExceptionally(e);
        }
    }

    String address() throws Exception {
        return address.get(90, TimeUnit.SECONDS);
    }

    @Override
    public void close() {
        process.destroy();
        try {
            if (!process.waitFor(5, TimeUnit.SECONDS)) {
                process.destroyForcibly().waitFor(5, TimeUnit.SECONDS);
            }
        } catch (InterruptedException e) {
            process.destroyForcibly();
            Thread.currentThread().interrupt();
        }
    }
}
