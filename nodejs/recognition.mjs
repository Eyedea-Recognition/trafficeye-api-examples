// Read license plates and recognize vehicle make, model and color with the TrafficEye REST API.
//
// Requires: Node.js 18 or newer (built-in fetch and FormData, no packages to install)
// Run:      TRAFFICEYE_API_KEY=your_api_key node recognition.mjs car.jpg
//           (or an image URL, e.g. the snapshot URL of a camera)
// Docs:     https://trafficeye.ai/api   OpenAPI: https://trafficeye.ai/openapi.json
import { readFile } from 'node:fs/promises';
import { basename, extname } from 'node:path';

const API_URL = process.env.TRAFFICEYE_API_URL ?? 'https://api.trafficeye.ai/v1';
const API_KEY = process.env.TRAFFICEYE_API_KEY; // your key: https://trafficeye.ai/user/licenses
const RETRY_STATUSES = [502, 503, 504, 520, 521]; // the service is briefly unavailable: try once more
const imageSource = process.argv[2];

if (!API_KEY || process.argv.length !== 3) {
  console.error('Usage: TRAFFICEYE_API_KEY=your_api_key node recognition.mjs IMAGE_FILE_OR_URL');
  process.exit(1);
}

// The image: a local file, or an image URL (the type then comes from the server's Content-Type).
let image;
let fileName;
let contentType = '';
try {
  if (/^https?:\/\//.test(imageSource)) {
    const download = await fetch(imageSource, { signal: AbortSignal.timeout(30_000) });
    if (!download.ok) throw new Error(`HTTP ${download.status}`);
    image = Buffer.from(await download.arrayBuffer());
    fileName = basename(new URL(imageSource).pathname) || 'image.jpg';
    contentType = (download.headers.get('content-type') ?? '').split(';')[0];
  } else {
    image = await readFile(imageSource);
    fileName = basename(imageSource);
  }
} catch (error) {
  console.error(`Error: cannot read the image: ${error.message}`);
  process.exit(1);
}
if (!contentType.startsWith('image/')) {
  const imageTypes = { '.png': 'image/png', '.webp': 'image/webp', '.bmp': 'image/bmp', '.tif': 'image/tiff', '.tiff': 'image/tiff', '.avif': 'image/avif' };
  contentType = imageTypes[extname(fileName).toLowerCase()] ?? 'image/jpeg';
}

// Optional "request" field (all values below are the defaults):
const options = {
  // DETECTION finds vehicles and plates, OCR reads the plate text,
  // MMR recognizes make, model, color and category. Leave out MMR to pay for plates only.
  tasks: ['DETECTION', 'OCR', 'MMR'],
  // Plate OCR region: 801 World Wide, 800 Europe, 553 Americas, 555 Middle East + Africa,
  // 556 Asia, 557 Oceania.
  ocrModuleId: 801,
  // true keeps the image / the plate text in your request history on trafficeye.ai.
  saveImage: false,
  savePlateText: false,
};

const form = new FormData();
form.append('file', new Blob([image], { type: contentType }), fileName);
form.append('request', JSON.stringify(options));

let response;
for (let attempt = 1; attempt <= 2; attempt++) {
  try {
    // Do not set Content-Type yourself: fetch adds multipart/form-data with the boundary.
    response = await fetch(`${API_URL}/recognition`, {
      method: 'POST',
      headers: { apikey: API_KEY },
      body: form,
      signal: AbortSignal.timeout(60_000),
    });
    if (attempt === 2 || !RETRY_STATUSES.includes(response.status)) break;
  } catch (error) { // network error or timeout
    if (attempt === 2) {
      console.error(`Error: ${error.cause?.message ?? error.message}`);
      process.exit(1);
    }
  }
  await new Promise(resolve => setTimeout(resolve, 1000));
}

if (response.status !== 200) {
  // Errors are plain text, e.g. 401 "Invalid API key." or 403 "No credit to run SDK."
  console.error(`Error ${response.status}: ${await response.text()}`);
  process.exit(1);
}

const result = await response.json();
const roadUsers = result.data.combinations.flatMap(combination => combination.roadUsers);
if (roadUsers.length === 0) {
  console.log('No vehicles found.');
}

roadUsers.forEach((roadUser, index) => {
  const plates = (roadUser.plates ?? []).filter(plate => plate.text).map(plate => plate.text.value).join(',');
  const mmr = roadUser.mmr ?? {};
  const [make, model, color, category] = ['make', 'model', 'color', 'category'].map(field => mmr[field]?.value ?? '-');
  console.log(`Vehicle ${index + 1}: plate=${plates || '-'} make=${make} model=${model} color=${color} category=${category}`);
});

console.log(`Cost: ${result.cost} Eyecoins, credit left: ${result.credit}`);
