# TrafficEye API examples

Runnable examples for the [TrafficEye](https://trafficeye.ai) REST API in **curl, Python, Node.js, C#, PHP and Java**:
**license plate recognition (ANPR/ALPR)**, **vehicle detection**, **OCR** and
**vehicle make, model, color and category recognition (MMR)** from a single image.

Every example sends one image and prints what the API found:

```text
Vehicle 1: plate=CV50070 make=VW model=Passat color=WHITE category=CAR
Cost: 2 Eyecoins, credit left: 998
```

The same examples are on the [API documentation page](https://trafficeye.ai/api#examples). Each one is tested
automatically: it must send the request exactly as the API expects it and read the documented response.

## Why TrafficEye

Built on [Eyedea](https://www.eyedea.ai) recognition technology, developed since 2006:

- **Accurate plate reading:** over 99% full-plate accuracy in image-optimized installations, with plate text, country/state and plate type. Covers Europe, the Americas, Africa, Asia, Oceania and the Middle East, day and night. [Learn more about ANPR](https://www.eyedea.ai/products/number-plate-reading-anpr)
- **Detailed vehicle recognition:** 374 makes, 3,085 models and 8,030 generations, plus color, category and visual tags. Over 99% make and over 98% model accuracy. Works without a visible plate. [Learn more about MMR](https://www.eyedea.ai/products/make-and-model-recognition-mmr)

*Accuracy depends on image quality, camera setup and region.*

## Quick start

1. Create an account at [trafficeye.ai](https://trafficeye.ai/signup) (new accounts get free trial credits) and copy
   your API key from [trafficeye.ai/user/licenses](https://trafficeye.ai/user/licenses).
2. Clone this repository and set the key:

   ```bash
   git clone https://github.com/Eyedea-Recognition/trafficeye-api-examples.git
   cd trafficeye-api-examples
   export TRAFFICEYE_API_KEY=your_api_key        # Windows PowerShell: $env:TRAFFICEYE_API_KEY="your_api_key"
   ```

3. Run the example in your language on one of the bundled images:

| Language | Requires | Run (in the language's folder) |
|----------|----------|--------------------------------|
| [curl](curl/recognition.sh) | curl 7.76+ | `sh recognition.sh ../images/example_image_01.jpg` |
| [Python](python/recognition.py) | Python 3.8+, `pip install requests` | `python recognition.py ../images/example_image_01.jpg` |
| [Node.js](nodejs/recognition.mjs) | Node.js 18+ | `node recognition.mjs ../images/example_image_01.jpg` |
| [C#](csharp/Recognition.cs) | .NET 10+ | `dotnet run Recognition.cs -- ../images/example_image_01.jpg` |
| [PHP](php/recognition.php) | PHP 8.1+ with curl | `php recognition.php ../images/example_image_01.jpg` |
| [Java](java/Recognition.java) | Java 17+, Maven | `mvn -q compile exec:java -Dexec.args="../images/example_image_01.jpg"` |

No packages to install except `requests` for Python and Jackson for Java (Maven gets it from [pom.xml](java/pom.xml)).
The C# code also works in any .NET 8+ project.

Every example also takes an image URL instead of a file, e.g. the snapshot URL of a camera:
`python recognition.py http://camera.local/snapshot.jpg`. It sends all options of the `request` field with their
default values, so you see what to change, and it tries once more after a second when the service is briefly
unavailable (a network error, HTTP 502, 503, 504, or Cloudflare's 520 and 521).

## How the API works

- `POST https://api.trafficeye.ai/v1/recognition` with `multipart/form-data`:
  - `file`: the image (JPG, PNG, BMP, TIFF, WEBP or AVIF)
  - `request` (optional): a JSON object as a text field, e.g. `{"tasks": ["DETECTION", "OCR"]}` for plates only, or
    `{"ocrModuleId": 553}` for the Americas plate OCR module
- Header `apikey: <your API key>`
- The response is JSON: `data.combinations[].roadUsers[]` holds every vehicle with its `plates[].text.value` and
  `mmr.make.value`, `mmr.model.value`, `mmr.color.value`, `mmr.category.value`, plus `cost` and your `credit`.
- Errors are plain text with the HTTP status, e.g. `401 Invalid API key.` or `403 No credit to run SDK.`
- `GET https://api.trafficeye.ai/v1/info` lists the running engines and is free.

| Task        | Result                                                    |
|-------------|-----------------------------------------------------------|
| `DETECTION` | Vehicles, license plates and windshields with positions   |
| `OCR`       | License plate text and plate type                         |
| `MMR`       | Vehicle make, model, generation, color, category and tags |

Plate reading (ANPR) and make and model recognition (MMR) cost 1 Eyecoin each, so leaving out `MMR` costs less.

## Documentation

- [API documentation](https://trafficeye.ai/api): endpoints, every request field, the JSON response and status codes
- [OpenAPI 3.1 specification](openapi.json) (also at [trafficeye.ai/openapi.json](https://trafficeye.ai/openapi.json)):
  import it into Postman, generate a client, or give it to your AI coding assistant

## License

[MIT](LICENSE)
