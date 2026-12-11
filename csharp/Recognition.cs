// Read license plates and recognize vehicle make, model and color with the TrafficEye REST API.
//
// Requires: .NET 10 or newer (runs as a single file, no project needed; the code works in any .NET 8+ project too)
// Run:      TRAFFICEYE_API_KEY=your_api_key dotnet run Recognition.cs -- car.jpg
//           (or an image URL, e.g. the snapshot URL of a camera)
// Docs:     https://trafficeye.ai/api   OpenAPI: https://trafficeye.ai/openapi.json
using System.Net.Http.Headers;
using System.Text.Json.Nodes;

var apiUrl = Environment.GetEnvironmentVariable("TRAFFICEYE_API_URL") ?? "https://api.trafficeye.ai/v1";
var apiKey = Environment.GetEnvironmentVariable("TRAFFICEYE_API_KEY"); // your key: https://trafficeye.ai/user/licenses
int[] retryStatuses = [502, 503, 504, 520, 521]; // the service is briefly unavailable: try once more

if (string.IsNullOrEmpty(apiKey) || args.Length != 1)
{
    Console.Error.WriteLine("Usage: TRAFFICEYE_API_KEY=your_api_key dotnet run Recognition.cs -- IMAGE_FILE_OR_URL");
    return 1;
}
var imageSource = args[0];

// One HttpClient for all requests (in a long-running application, keep it for its whole life).
using var http = new HttpClient { Timeout = TimeSpan.FromSeconds(60) };

// The image: a local file, or an image URL (the type then comes from the server's Content-Type).
byte[] image;
string fileName;
var contentType = "";
try
{
    if (imageSource.StartsWith("http://") || imageSource.StartsWith("https://"))
    {
        using var download = await http.GetAsync(imageSource);
        download.EnsureSuccessStatusCode();
        image = await download.Content.ReadAsByteArrayAsync();
        fileName = Path.GetFileName(new Uri(imageSource).AbsolutePath) is { Length: > 0 } name ? name : "image.jpg";
        contentType = download.Content.Headers.ContentType?.MediaType ?? "";
    }
    else
    {
        image = await File.ReadAllBytesAsync(imageSource);
        fileName = Path.GetFileName(imageSource);
    }
}
catch (Exception error) when (error is IOException or UnauthorizedAccessException or HttpRequestException or TaskCanceledException)
{
    Console.Error.WriteLine($"Error: cannot read the image: {error.Message}");
    return 1;
}
if (!contentType.StartsWith("image/"))
{
    contentType = Path.GetExtension(fileName).ToLowerInvariant() switch
    {
        ".png" => "image/png", ".webp" => "image/webp", ".bmp" => "image/bmp",
        ".tif" or ".tiff" => "image/tiff", ".avif" => "image/avif", _ => "image/jpeg",
    };
}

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

HttpResponseMessage response = null!;
for (var attempt = 1; attempt <= 2; attempt++)
{
    var form = new MultipartFormDataContent();
    var file = new ByteArrayContent(image);
    file.Headers.ContentType = new MediaTypeHeaderValue(contentType);
    form.Add(file, "file", fileName);
    form.Add(new StringContent(options.ToJsonString()), "request");
    var request = new HttpRequestMessage(HttpMethod.Post, $"{apiUrl}/recognition") { Content = form };
    request.Headers.Add("apikey", apiKey);
    try
    {
        response = await http.SendAsync(request);
        if (attempt == 2 || !retryStatuses.Contains((int)response.StatusCode)) break;
    }
    catch (Exception error) when (error is HttpRequestException or TaskCanceledException) // network error or timeout
    {
        if (attempt == 2)
        {
            Console.Error.WriteLine($"Error: {error.Message}");
            return 1;
        }
    }
    await Task.Delay(1000);
}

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
