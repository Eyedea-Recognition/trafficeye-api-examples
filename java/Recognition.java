// Read license plates and recognize vehicle make, model and color with the TrafficEye REST API.
//
// Requires: Java 17 or newer and Maven (the pom.xml next to this file adds Jackson for JSON)
// Run:      TRAFFICEYE_API_KEY=your_api_key mvn -q compile exec:java -Dexec.args="car.jpg"
// Docs:     https://trafficeye.ai/api   OpenAPI: https://trafficeye.ai/openapi.json
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

public class Recognition {
    public static void main(String[] args) throws Exception {
        String apiUrl = Objects.requireNonNullElse(System.getenv("TRAFFICEYE_API_URL"), "https://api.trafficeye.ai/v1");
        String apiKey = System.getenv("TRAFFICEYE_API_KEY"); // your key: https://trafficeye.ai/user/licenses

        if (apiKey == null || apiKey.isEmpty() || args.length != 1) {
            System.err.println("Usage: TRAFFICEYE_API_KEY=your_api_key mvn -q compile exec:java -Dexec.args=IMAGE");
            System.exit(1);
        }
        Path imagePath = Path.of(args[0]);
        String contentType = Objects.requireNonNullElse(Files.probeContentType(imagePath), "image/jpeg");
        ObjectMapper json = new ObjectMapper();

        // Optional "request" field (all values below are the defaults):
        Map<String, Object> options = new LinkedHashMap<>();
        // DETECTION finds vehicles and plates, OCR reads the plate text,
        // MMR recognizes make, model, color and category. Leave out MMR to pay for plates only.
        options.put("tasks", List.of("DETECTION", "OCR", "MMR"));
        // Plate OCR region: 801 World Wide, 800 Europe, 553 Americas, 555 Middle East + Africa,
        // 556 Asia, 557 Oceania.
        options.put("ocrModuleId", 801);
        // true keeps the image / the plate text in your request history on trafficeye.ai.
        options.put("saveImage", false);
        options.put("savePlateText", false);

        // multipart/form-data body with the "file" and "request" fields
        String boundary = "TrafficEye-" + UUID.randomUUID();
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        body.write(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\""
                + imagePath.getFileName() + "\"\r\nContent-Type: " + contentType + "\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        body.write(Files.readAllBytes(imagePath));
        body.write(("\r\n--" + boundary + "\r\nContent-Disposition: form-data; name=\"request\"\r\n\r\n"
                + json.writeValueAsString(options) + "\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));

        HttpRequest request = HttpRequest.newBuilder(URI.create(apiUrl + "/recognition"))
                .header("apikey", apiKey)
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .timeout(Duration.ofSeconds(60))
                .POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray()))
                .build();
        HttpResponse<String> response = HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());

        if (response.statusCode() != 200) {
            // Errors are plain text, e.g. 401 "Invalid API key." or 403 "No credit to run SDK."
            System.err.println("Error " + response.statusCode() + ": " + response.body());
            System.exit(1);
        }

        JsonNode result = json.readTree(response.body());
        List<JsonNode> roadUsers = new ArrayList<>();
        result.path("data").path("combinations").forEach(combination -> combination.path("roadUsers").forEach(roadUsers::add));
        if (roadUsers.isEmpty()) {
            System.out.println("No vehicles found.");
        }

        for (int i = 0; i < roadUsers.size(); i++) {
            JsonNode roadUser = roadUsers.get(i);
            List<String> plates = new ArrayList<>();
            roadUser.path("plates").forEach(plate -> {
                if (plate.has("text")) plates.add(plate.path("text").path("value").asText());
            });
            JsonNode mmr = roadUser.path("mmr");
            System.out.printf("Vehicle %d: plate=%s make=%s model=%s color=%s category=%s%n", i + 1,
                    plates.isEmpty() ? "-" : String.join(",", plates), mmr.path("make").path("value").asText("-"),
                    mmr.path("model").path("value").asText("-"), mmr.path("color").path("value").asText("-"),
                    mmr.path("category").path("value").asText("-"));
        }

        System.out.printf("Cost: %d Eyecoins, credit left: %d%n", result.path("cost").asInt(), result.path("credit").asInt());
    }
}
