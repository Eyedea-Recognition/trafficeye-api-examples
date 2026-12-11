// Read license plates and recognize vehicle make, model and color with the TrafficEye REST API.
//
// Requires: Java 17 or newer and Maven (the pom.xml next to this file adds Jackson for JSON)
// Run:      TRAFFICEYE_API_KEY=your_api_key mvn -q compile exec:java -Dexec.args="car.jpg"
//           (or an image URL, e.g. the snapshot URL of a camera)
// Docs:     https://trafficeye.ai/api   OpenAPI: https://trafficeye.ai/openapi.json
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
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
    // The service is briefly unavailable: try once more.
    private static final List<Integer> RETRY_STATUSES = List.of(502, 503, 504, 520, 521);

    public static void main(String[] args) throws Exception {
        String apiUrl = Objects.requireNonNullElse(System.getenv("TRAFFICEYE_API_URL"), "https://api.trafficeye.ai/v1");
        String apiKey = System.getenv("TRAFFICEYE_API_KEY"); // your key: https://trafficeye.ai/user/licenses

        if (apiKey == null || apiKey.isEmpty() || args.length != 1) {
            System.err.println("Usage: TRAFFICEYE_API_KEY=your_api_key mvn -q compile exec:java -Dexec.args=IMAGE_FILE_OR_URL");
            System.exit(1);
        }
        String imageSource = args[0];
        HttpClient http = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL).build();
        ObjectMapper json = new ObjectMapper();

        // The image: a local file, or an image URL (the type then comes from the server's Content-Type).
        byte[] image;
        String fileName;
        String contentType = "";
        try {
            if (imageSource.startsWith("http://") || imageSource.startsWith("https://")) {
                HttpResponse<byte[]> download = http.send(HttpRequest.newBuilder(URI.create(imageSource))
                        .timeout(Duration.ofSeconds(30)).build(), HttpResponse.BodyHandlers.ofByteArray());
                if (download.statusCode() != 200) throw new IOException("HTTP " + download.statusCode());
                image = download.body();
                String path = URI.create(imageSource).getPath();
                fileName = path == null || path.endsWith("/") || path.isEmpty() ? "image.jpg" : path.substring(path.lastIndexOf('/') + 1);
                contentType = download.headers().firstValue("Content-Type").orElse("").split(";")[0];
            } else {
                Path imagePath = Path.of(imageSource);
                image = Files.readAllBytes(imagePath);
                fileName = imagePath.getFileName().toString();
                contentType = Objects.requireNonNullElse(Files.probeContentType(imagePath), "");
            }
        } catch (IOException error) {
            System.err.println("Error: cannot read the image: " + error);
            System.exit(1);
            return;
        }
        if (!contentType.startsWith("image/")) {
            contentType = "image/jpeg";
        }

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
                + fileName + "\"\r\nContent-Type: " + contentType + "\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        body.write(image);
        body.write(("\r\n--" + boundary + "\r\nContent-Disposition: form-data; name=\"request\"\r\n\r\n"
                + json.writeValueAsString(options) + "\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));

        HttpRequest request = HttpRequest.newBuilder(URI.create(apiUrl + "/recognition"))
                .header("apikey", apiKey)
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .timeout(Duration.ofSeconds(60))
                .POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray()))
                .build();
        HttpResponse<String> response = null;
        for (int attempt = 1; attempt <= 2; attempt++) {
            try {
                response = http.send(request, HttpResponse.BodyHandlers.ofString());
                if (attempt == 2 || !RETRY_STATUSES.contains(response.statusCode())) break;
            } catch (IOException error) { // network error or timeout
                if (attempt == 2) {
                    System.err.println("Error: " + error);
                    System.exit(1);
                }
            }
            Thread.sleep(1000);
        }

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
