<?php
// Read license plates and recognize vehicle make, model and color with the TrafficEye REST API.
//
// Requires: PHP 8.0 or newer with the curl extension
// Run:      TRAFFICEYE_API_KEY=your_api_key php recognition.php car.jpg
// Docs:     https://trafficeye.ai/api   OpenAPI: https://trafficeye.ai/openapi.json

$apiUrl = getenv('TRAFFICEYE_API_URL') ?: 'https://api.trafficeye.ai/v1';
$apiKey = getenv('TRAFFICEYE_API_KEY'); // your key: https://trafficeye.ai/user/licenses

if (!$apiKey || $argc !== 2) {
    fwrite(STDERR, "Usage: TRAFFICEYE_API_KEY=your_api_key php recognition.php IMAGE\n");
    exit(1);
}
$imagePath = $argv[1];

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

$curl = curl_init("$apiUrl/recognition");
curl_setopt_array($curl, [
    CURLOPT_POST => true,
    CURLOPT_HTTPHEADER => ["apikey: $apiKey"],
    CURLOPT_POSTFIELDS => [
        'file' => new CURLFile($imagePath, mime_content_type($imagePath) ?: 'image/jpeg', basename($imagePath)),
        'request' => json_encode($options),
    ],
    CURLOPT_RETURNTRANSFER => true,
    CURLOPT_TIMEOUT => 60,
]);
$body = curl_exec($curl);
if ($body === false) {
    fwrite(STDERR, 'Error: ' . curl_error($curl) . "\n");
    exit(1);
}

$status = curl_getinfo($curl, CURLINFO_RESPONSE_CODE);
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
