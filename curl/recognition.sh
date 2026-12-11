#!/bin/sh
# Read license plates and recognize vehicle make, model and color with the TrafficEye REST API.
#
# Requires: curl 7.76 or newer
# Run:      TRAFFICEYE_API_KEY=your_api_key sh recognition.sh car.jpg
# Docs:     https://trafficeye.ai/api   OpenAPI: https://trafficeye.ai/openapi.json
#
# The optional "request" field: DETECTION finds vehicles and plates, OCR reads the plate text,
# MMR recognizes make, model, color and category. Add e.g. "ocrModuleId":553 for the Americas.
# Prints the JSON response; on an error prints the plain-text message and exits with a non-zero code.

curl --silent --show-error --fail-with-body \
  -X POST "${TRAFFICEYE_API_URL:-https://api.trafficeye.ai/v1}/recognition" \
  -H "apikey: $TRAFFICEYE_API_KEY" \
  -F "file=@$1" \
  -F 'request={"tasks":["DETECTION","OCR","MMR"]}'
