#!/bin/sh
# Read license plates and recognize vehicle make, model and color with the TrafficEye REST API.
#
# Requires: curl 7.76 or newer
# Run:      TRAFFICEYE_API_KEY=your_api_key sh recognition.sh car.jpg
#           (or an image URL, e.g. the snapshot URL of a camera)
# Docs:     https://trafficeye.ai/api   OpenAPI: https://trafficeye.ai/openapi.json
#
# The optional "request" field (all values below are the defaults):
#   tasks:          DETECTION finds vehicles and plates, OCR reads the plate text, MMR recognizes
#                   make, model, color and category. Leave out MMR to pay for plates only.
#   ocrModuleId:    plate OCR region: 801 World Wide, 800 Europe, 553 Americas,
#                   555 Middle East + Africa, 556 Asia, 557 Oceania.
#   saveImage, savePlateText: true keeps the image / the plate text in your request history.
# Prints the JSON response; on an error prints the plain-text message and exits with a non-zero code.
# --retry 1: one more try after a second when the service is briefly unavailable (timeout, 5xx).

if [ -z "${TRAFFICEYE_API_KEY:-}" ] || [ $# -ne 1 ]; then
  echo "Usage: TRAFFICEYE_API_KEY=your_api_key sh recognition.sh IMAGE_FILE_OR_URL" >&2
  exit 1
fi

image="file=@$1"
case "$1" in
  http://*|https://*)   # an image URL: download it, the type comes from the server's Content-Type
    file=$(mktemp) || exit 1
    trap 'rm -f "$file"' EXIT
    type=$(curl --silent --show-error --fail --location --max-time 30 -o "$file" -w '%{content_type}' "$1") || exit 1
    case "$type" in image/*) ;; *) type=image/jpeg ;; esac
    name=$(basename "${1%%\?*}")
    image="file=@$file;type=${type%%;*};filename=${name:-image.jpg}"
    ;;
esac

curl --silent --show-error --fail-with-body --retry 1 --retry-delay 1 --max-time 60 \
  -X POST "${TRAFFICEYE_API_URL:-https://api.trafficeye.ai/v1}/recognition" \
  -H "apikey: $TRAFFICEYE_API_KEY" \
  -F "$image" \
  -F 'request={"tasks":["DETECTION","OCR","MMR"],"ocrModuleId":801,"saveImage":false,"savePlateText":false}'
