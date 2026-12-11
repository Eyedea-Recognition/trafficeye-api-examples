<?php
// Read license plates and recognize vehicle make, model and color with the TrafficEye REST API.
//
// Requires: PHP 8.1 or newer with the curl extension
// Run:      TRAFFICEYE_API_KEY=your_api_key php recognition.php car.jpg
//           (or an image URL, e.g. the snapshot URL of a camera)
// Docs:     https://trafficeye.ai/api   OpenAPI: https://trafficeye.ai/openapi.json

$apiUrl = getenv('TRAFFICEYE_API_URL') ?: 'https://api.trafficeye.ai/v1';
$apiKey = getenv('TRAFFICEYE_API_KEY'); // your key: https://trafficeye.ai/user/licenses
$retryStatuses = [502, 503, 504, 520, 521]; // the service is briefly unavailable: try once more

if (!$apiKey || $argc !== 2) {
    fwrite(STDERR, "Usage: TRAFFICEYE_API_KEY=your_api_key php recognition.php IMAGE_FILE_OR_URL\n");
    exit(1);
}
$imageSource = $argv[1];

// The image: a local file, or an image URL (the type then comes from the server's Content-Type).
if (preg_match('#^https?://#', $imageSource)) {
    $download = curl_init($imageSource);
    curl_setopt_array($download, [CURLOPT_RETURNTRANSFER => true, CURLOPT_FOLLOWLOCATION => true, CURLOPT_TIMEOUT => 30]);
    $image = curl_exec($download);
    $downloadStatus = curl_getinfo($download, CURLINFO_RESPONSE_CODE);
    if ($image === false || $downloadStatus !== 200) {
        fwrite(STDERR, 'Error: cannot read the image: ' . ($image === false ? curl_error($download) : "HTTP $downloadStatus") . "\n");
        exit(1);
    }
    $fileName = basename(parse_url($imageSource, PHP_URL_PATH) ?? '') ?: 'image.jpg';
    $contentType = explode(';', (string) curl_getinfo($download, CURLINFO_CONTENT_TYPE))[0];
} else {
    $image = @file_get_contents($imageSource);
    if ($image === false) {
        fwrite(STDERR, "Error: cannot read the image: $imageSource\n");
        exit(1);
    }
    $fileName = basename($imageSource);
    $contentType = (string) mime_content_type($imageSource);
}
if (!str_starts_with($contentType, 'image/')) {
    $contentType = 'image/jpeg';
}

// Optional "request" field (all values below are the defaults):
$options = [
    // DETECTION finds vehicles and plates, OCR reads the plate text,
    // MMR recognizes make, model, color and category. Leave out MMR to pay for plates only.
    'tasks' => ['DETECTION', 'OCR', 'MMR'],
    // Plate OCR region: 801 World Wide, 800 Europe, 553 Americas, 555 Middle East + Africa,
    // 556 Asia, 557 Oceania.
    'ocrModuleId' => 801,
    // true keeps the image / the plate text in your request history on trafficeye.ai.
    'saveImage' => false,
    'savePlateText' => false,
];

for ($attempt = 1; $attempt <= 2; $attempt++) {
    $curl = curl_init("$apiUrl/recognition");
    curl_setopt_array($curl, [
        CURLOPT_POST => true,
        CURLOPT_HTTPHEADER => ["apikey: $apiKey"],
        CURLOPT_POSTFIELDS => [
            'file' => new CURLStringFile($image, $fileName, $contentType),
            'request' => json_encode($options),
        ],
        CURLOPT_RETURNTRANSFER => true,
        CURLOPT_TIMEOUT => 60,
    ]);
    $body = curl_exec($curl); // false on a network error or timeout
    $status = curl_getinfo($curl, CURLINFO_RESPONSE_CODE);
    if ($attempt === 2 || ($body !== false && !in_array($status, $retryStatuses, true))) {
        break;
    }
    sleep(1);
}

if ($body === false) {
    fwrite(STDERR, 'Error: ' . curl_error($curl) . "\n");
    exit(1);
}
if ($status !== 200) {
    // Errors are plain text, e.g. 401 "Invalid API key." or 403 "No credit to run SDK."
    fwrite(STDERR, "Error $status: $body\n");
    exit(1);
}

$result = json_decode($body, true);
$roadUsers = array_merge(...array_column($result['data']['combinations'], 'roadUsers'));
if (!$roadUsers) {
    echo "No vehicles found.\n";
}

foreach ($roadUsers as $index => $roadUser) {
    $plates = implode(',', array_column(array_column($roadUser['plates'] ?? [], 'text'), 'value'));
    $mmr = fn(string $field) => $roadUser['mmr'][$field]['value'] ?? '-';
    printf("Vehicle %d: plate=%s make=%s model=%s color=%s category=%s\n",
        $index + 1, $plates ?: '-', $mmr('make'), $mmr('model'), $mmr('color'), $mmr('category'));
}

printf("Cost: %d Eyecoins, credit left: %d\n", $result['cost'], $result['credit']);
