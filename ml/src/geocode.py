"""Reverse geocoding: turn coordinates into a human place name.

Uses OpenStreetMap Nominatim — free, keyless. Per Nominatim's usage policy
this is light use only (one lookup per user button press, not a live tracker)
and requires a descriptive User-Agent.

Improvements over v1:
- zoom=18 for finer street-level granularity
- Smarter name picker: builds a "Road, Neighbourhood, City" string instead
  of returning only the first matching key.
- Cleans up Nominatim's full display_name (very long) as a last resort.
- Full address dataclass so the UI can show as much or as little as desired.
"""

import json
import re
import urllib.request
from dataclasses import dataclass, field
from typing import Optional

NOMINATIM_URL = "https://nominatim.openstreetmap.org/reverse"
USER_AGENT = "BlindAssistPrototype/2.0 (student final-year project; no commercial use)"
TIMEOUT_SECONDS = 8

# Keys used to build the short spoken name, in preferred order.
# We collect the best "point of interest", "street", and "area" and combine.
_POI_KEYS = ("attraction", "tourism", "building", "amenity", "shop", "office", "leisure")
_STREET_KEYS = ("road", "pedestrian", "footway", "path", "cycleway", "street")
_AREA_KEYS = ("neighbourhood", "quarter", "suburb", "village", "town", "city_district", "city", "county", "state")


@dataclass
class PlaceResult:
    """A human-readable place name (and optional components), or a clear error."""

    name: Optional[str]          # short speakable name, e.g. "Lazimpat, Kathmandu"
    poi: Optional[str]           # point of interest, e.g. "British Council"
    street: Optional[str]        # road / path name
    area: Optional[str]          # suburb / city
    country: Optional[str]       # country name
    ok: bool
    message: str
    raw_address: dict = field(default_factory=dict)

    def display(self) -> str:
        """Short summary for the UI."""
        if not self.ok:
            return f"Place name unavailable — {self.message}"
        return self.name or "Unknown place"

    def spoken(self) -> str:
        """Natural phrase for TTS, e.g. 'near British Council, Lazimpat, Kathmandu'."""
        if not self.ok or not self.name:
            return "location name unavailable"
        return f"near {self.name}"


def _error_result(message: str) -> PlaceResult:
    return PlaceResult(
        name=None, poi=None, street=None, area=None, country=None,
        ok=False, message=message,
    )


def _first_of(address: dict, keys) -> Optional[str]:
    """Return the first non-empty value in address for any of the given keys."""
    for key in keys:
        val = address.get(key)
        if val:
            return str(val).strip()
    return None


def _clean_display_name(display_name: str) -> str:
    """Strip the country suffix from Nominatim's verbose display_name.

    Nominatim returns e.g. "Lazimpat, Kathmandu, Bagmati Province, Nepal".
    We keep at most the first 3 comma-separated parts.
    """
    parts = [p.strip() for p in display_name.split(",")]
    return ", ".join(parts[:3])


def _build_name(address: dict, display_name: str) -> tuple:
    """Return (short_name, poi, street, area, country)."""
    poi = _first_of(address, _POI_KEYS)
    street = _first_of(address, _STREET_KEYS)
    area = _first_of(address, _AREA_KEYS)
    country = address.get("country")

    # Build a short spoken name from the available parts
    parts = []
    if poi:
        parts.append(poi)
    if street:
        parts.append(street)
    if area:
        parts.append(area)

    if parts:
        name = ", ".join(parts)
    elif display_name:
        name = _clean_display_name(display_name)
    else:
        name = None

    return name, poi, street, area, country


def reverse_geocode(
    latitude: float, longitude: float, timeout: float = TIMEOUT_SECONDS
) -> PlaceResult:
    """Return a human place name for a coordinate pair, or a clear error.

    Never raises: any network/service/parsing failure becomes a PlaceResult
    with ok=False.

    Args:
        latitude:  decimal degrees, e.g. 27.7172
        longitude: decimal degrees, e.g. 85.3240
        timeout:   HTTP request timeout in seconds
    """
    url = (
        f"{NOMINATIM_URL}?format=jsonv2&lat={latitude:.6f}&lon={longitude:.6f}"
        "&zoom=18&addressdetails=1"
    )
    request = urllib.request.Request(url, headers={"User-Agent": USER_AGENT})

    try:
        with urllib.request.urlopen(request, timeout=timeout) as response:
            data = json.loads(response.read().decode("utf-8"))
    except Exception as exc:
        return _error_result(f"Network error: {exc.__class__.__name__}: {exc}")

    if not isinstance(data, dict):
        return _error_result("Unexpected response from Nominatim.")
    if "error" in data:
        return _error_result(str(data["error"]))

    address = data.get("address") or {}
    display_name = data.get("display_name", "")

    name, poi, street, area, country = _build_name(address, display_name)

    if not name:
        return _error_result("No place found for these coordinates.")

    return PlaceResult(
        name=name,
        poi=poi,
        street=street,
        area=area,
        country=country,
        ok=True,
        message="OpenStreetMap Nominatim (zoom 18).",
        raw_address=address,
    )
