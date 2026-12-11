// Read license plates and recognize vehicle make, model and color with the TrafficEye REST API.
//
// Requires: .NET 10 or newer (runs as a single file, no project needed; the code works in any .NET 6+ project too)
// Run:      TRAFFICEYE_API_KEY=your_api_key dotnet run Recognition.cs -- car.jpg
// Docs:     https://trafficeye.ai/api   OpenAPI: https://trafficeye.ai/openapi.json
using System.Net.Http.Headers;
using System.Text.Json.Nodes;

var apiUrl = Environment.GetEnvironmentVariable("TRAFFICEYE_API_URL") ?? "https://api.trafficeye.ai/v1";
var apiKey = Environment.GetEnvironmentVariable("TRAFFICEYE_API_KEY"); // your key: https://trafficeye.ai/user/licenses

if (string.IsNullOrEmpty(apiKey) || args.Length != 1)
{
    Console.Error.WriteLine("Usage: TRAFFICEYE_API_KEY=your_api_key dotnet run Recognition.cs -- IMAGE");
    return 1;
}
var imagePath = args[0];
var contentType = Path.GetExtension(imagePath).ToLowerInvariant() switch
{
    ".png" => "image/png", ".webp" => "image/webp", ".bmp" => "image/bmp",
    ".tif" or ".tiff" => "image/tiff", ".avif" => "image/avif", _ => "image/jpeg",
};

// Optional "request" field (all values below are the defaults).
// JsonObject rather than JsonSerializer: single-file apps are trimmed, without reflection-based serialization.
var options = new JsonObject
{
    // DETECTION finds vehicles and plates, OCR reads the plate text,
    // MMR recognizes make, model, color and category. Leave out MMR to pay for plates only.
    ["tasks"] = new JsonArray("DETECTION", "OCR", "MMR"),
    // Plate OCR region: 801 World Wide, 800 Europe, 553 Americas, 555 Middle East + Africa,
    // 556 Asia, 557 Oceania.
    ["ocrModuleId"] = 801,
    // true keeps the image / the plate text in your request history on trafficeye.ai.
    ["saveImage"] = false,
    ["savePlateText"] = false,
};

using var form = new MultipartFormDataContent();
var image = new ByteArrayContent(await File.ReadAllBytesAsync(imagePath));
image.Headers.ContentType = new MediaTypeHeaderValue(contentType);
form.Add(image, "file", Path.GetFileName(imagePath));
form.Add(new StringContent(options.ToJsonString()), "request");

using var http = new HttpClient { Timeout = TimeSpan.FromSeconds(60) };
using var request = new HttpRequestMessage(HttpMethod.Post, $"{apiUrl}/recognition") { Content = form };
request.Headers.Add("apikey", apiKey);
using var response = await http.SendAsync(request);
var body = await response.Content.ReadAsStringAsync();

if ((int)response.StatusCode != 200)
{
    // Errors are plain text, e.g. 401 "Invalid API key." or 403 "No credit to run SDK."
    Console.Error.WriteLine($"Error {(int)response.StatusCode}: {body}");
    return 1;
}

var result = JsonNode.Parse(body)!;
var roadUsers = result["data"]!["combinations"]!.AsArray().SelectMany(combination => combination!["roadUsers"]!.AsArray()).ToList();
if (roadUsers.Count == 0)
{
    Console.WriteLine("No vehicles found.");
}

for (var i = 0; i < roadUsers.Count; i++)
{
    var roadUser = roadUsers[i]!;
    var plates = string.Join(",", (roadUser["plates"]?.AsArray() ?? new JsonArray())
        .Where(plate => plate?["text"] != null).Select(plate => (string?)plate!["text"]!["value"]));
    string Mmr(string field) => (string?)roadUser["mmr"]?[field]?["value"] ?? "-";
    Console.WriteLine($"Vehicle {i + 1}: plate={(plates == "" ? "-" : plates)} make={Mmr("make")} model={Mmr("model")} color={Mmr("color")} category={Mmr("category")}");
}

Console.WriteLine($"Cost: {result["cost"]} Eyecoins, credit left: {result["credit"]}");
return 0;
