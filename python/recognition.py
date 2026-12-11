"""Read license plates and recognize vehicle make, model and color with the TrafficEye REST API.

Install:  pip install requests
Run:      TRAFFICEYE_API_KEY=your_api_key python recognition.py car.jpg
          (or an image URL, e.g. the snapshot URL of a camera)
Docs:     https://trafficeye.ai/api   OpenAPI: https://trafficeye.ai/openapi.json
"""
import json
import mimetypes
import os
import sys
import time
from urllib.parse import urlparse

import requests

API_URL = os.environ.get("TRAFFICEYE_API_URL", "https://api.trafficeye.ai/v1")
API_KEY = os.environ.get("TRAFFICEYE_API_KEY")  # your key: https://trafficeye.ai/user/licenses
RETRY_STATUSES = (502, 503, 504, 520, 521)  # the service is briefly unavailable: try once more

if not API_KEY or len(sys.argv) != 2:
    sys.exit("Usage: TRAFFICEYE_API_KEY=your_api_key python recognition.py IMAGE_FILE_OR_URL")
image_source = sys.argv[1]

# The image: a local file, or an image URL (the type then comes from the server's Content-Type).
try:
    if image_source.startswith(("http://", "https://")):
        download = requests.get(image_source, timeout=30)
        download.raise_for_status()
        image = download.content
        file_name = os.path.basename(urlparse(image_source).path) or "image.jpg"
        content_type = download.headers.get("Content-Type", "").split(";")[0]
    else:
        with open(image_source, "rb") as file:
            image = file.read()
        file_name = os.path.basename(image_source)
        content_type = ""
except (OSError, requests.RequestException) as error:
    sys.exit(f"Error: cannot read the image: {error}")
if not content_type.startswith("image/"):
    content_type = mimetypes.guess_type(file_name)[0] or "image/jpeg"

# Optional "request" field (all values below are the defaults):
options = {
    # DETECTION finds vehicles and plates, OCR reads the plate text,
    # MMR recognizes make, model, color and category. Leave out MMR to pay for plates only.
    "tasks": ["DETECTION", "OCR", "MMR"],
    # Plate OCR region: 801 World Wide, 800 Europe, 553 Americas, 555 Middle East + Africa,
    # 556 Asia, 557 Oceania.
    "ocrModuleId": 801,
    # True keeps the image / the plate text in your request history on trafficeye.ai.
    "saveImage": False,
    "savePlateText": False,
}

for attempt in (1, 2):
    try:
        response = requests.post(
            f"{API_URL}/recognition",
            headers={"apikey": API_KEY},
            files={"file": (file_name, image, content_type)},
            data={"request": json.dumps(options)},
            timeout=60,
        )
        if attempt == 2 or response.status_code not in RETRY_STATUSES:
            break
    except requests.RequestException as error:  # network error or timeout
        if attempt == 2:
            sys.exit(f"Error: {error}")
    time.sleep(1)

if response.status_code != 200:
    # Errors are plain text, e.g. 401 "Invalid API key." or 403 "No credit to run SDK."
    sys.exit(f"Error {response.status_code}: {response.text}")

result = response.json()
road_users = [ru for combination in result["data"]["combinations"] for ru in combination["roadUsers"]]
if not road_users:
    print("No vehicles found.")

for number, road_user in enumerate(road_users, start=1):
    plates = ",".join(plate["text"]["value"] for plate in road_user.get("plates", []) if "text" in plate)
    mmr = road_user.get("mmr", {})
    make, model, color, category = (mmr.get(field, {}).get("value", "-") for field in ("make", "model", "color", "category"))
    print(f"Vehicle {number}: plate={plates or '-'} make={make} model={model} color={color} category={category}")

print(f"Cost: {result['cost']} Eyecoins, credit left: {result['credit']}")
