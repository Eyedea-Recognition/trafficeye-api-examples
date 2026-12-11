"""Read license plates and recognize vehicle make, model and color with the TrafficEye REST API.

Install:  pip install requests
Run:      TRAFFICEYE_API_KEY=your_api_key python recognition.py car.jpg
Docs:     https://trafficeye.ai/api   OpenAPI: https://trafficeye.ai/openapi.json
"""
import json
import mimetypes
import os
import sys

import requests

API_URL = os.environ.get("TRAFFICEYE_API_URL", "https://api.trafficeye.ai/v1")
API_KEY = os.environ.get("TRAFFICEYE_API_KEY")  # your key: https://trafficeye.ai/user/licenses

if not API_KEY or len(sys.argv) != 2:
    sys.exit("Usage: TRAFFICEYE_API_KEY=your_api_key python recognition.py IMAGE")
image_path = sys.argv[1]
content_type = mimetypes.guess_type(image_path)[0] or "image/jpeg"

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

with open(image_path, "rb") as image:
    response = requests.post(
        f"{API_URL}/recognition",
        headers={"apikey": API_KEY},
        files={"file": (os.path.basename(image_path), image, content_type)},
        data={"request": json.dumps(options)},
        timeout=60,
    )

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
