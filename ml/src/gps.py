"""Location acquisition for the Blind Assist prototype.

Two strategies, tried in order:

1. **Browser GPS** (preferred, accurate)
   The Streamlit UI injects a tiny JS snippet that calls
   ``navigator.geolocation.getCurrentPosition()``.  When the user clicks
   "Get My Location" the browser asks for permission; on approval the real
   device GPS / Wi-Fi / cell-tower fix is passed back to Python via a
   Streamlit query-parameter bridge and handed to ``parse_browser_coords()``.
   This gives device-grade accuracy (metres, not kilometres).

2. **IP geolocation** (fallback, rough)
   If the browser denies permission, or if the app is run without a browser
   (e.g. headless tests), ``get_location_ip()`` queries two free, keyless
   services (ip-api.com, ipapi.co).  The result is clearly marked as
   IP-based so nobody mistakes it for device GPS.  Accuracy is typically
   5–50 km — good enough to name a city, not a street.

The rest of the code only ever calls ``parse_browser_coords()`` or
``get_location_ip()`` and reads a :class:`LocationResult`.

On Android this module will be replaced: ``get_location()`` becomes a thin
wrapper around the native ``LocationManager`` (GPS/network providers) that
builds the exact same ``LocationResult``.  Only this file changes.
"""

import json
import time
import urllib.request
from dataclasses import dataclass
from typing import List, Optional, Tuple

TIMEOUT_SECONDS = 8

# Free, keyless IP-geolocation services tried in order.
# ip-api.com blocks HTTPS on the free tier, so its HTTP URL is first.
_IP_SERVICES: List[Tuple[str, str]] = [
    (
        "ip-api.com",
        "http://ip-api.com/json/?fields=status,message,lat,lon,country,"
        "regionName,city,query",
    ),
    ("ipapi.co", "https://ipapi.co/json/"),
]

# Source labels shown in the UI.
SOURCE_BROWSER = "Browser GPS (device)"
SOURCE_IP = "IP geolocation (approximate)"
SOURCE_MANUAL = "Manual entry"
SOURCE_UNAVAILABLE = "unavailable"


@dataclass
class LocationResult:
    """A single location reading, or a clear error — never an exception."""

    latitude: Optional[float]
    longitude: Optional[float]
    source: str          # one of the SOURCE_* constants above
    accuracy_meters: Optional[float]   # None when the service doesn't report it
    timestamp: float
    ok: bool
    message: str

    # ------------------------------------------------------------------
    # Backwards-compat shim: old code referenced .provider
    # ------------------------------------------------------------------
    @property
    def provider(self) -> str:
        return self.source

    def is_browser_gps(self) -> bool:
        return self.source == SOURCE_BROWSER

    def is_ip_based(self) -> bool:
        return self.source == SOURCE_IP

    def display(self) -> str:
        """A short, honest summary used in the UI."""
        if not self.ok:
            return f"Location unavailable — {self.message}"
        acc = f", ±{self.accuracy_meters:.0f} m" if self.accuracy_meters else ""
        return (
            f"{self.latitude:.5f}, {self.longitude:.5f} "
            f"[{self.source}{acc}]"
        )


# ------------------------------------------------------------------
# Shared helpers
# ------------------------------------------------------------------

def _error_result(message: str) -> LocationResult:
    return LocationResult(
        latitude=None,
        longitude=None,
        source=SOURCE_UNAVAILABLE,
        accuracy_meters=None,
        timestamp=time.time(),
        ok=False,
        message=message,
    )


def _ok_result(lat, lon, source, accuracy_meters=None, message="") -> LocationResult:
    return LocationResult(
        latitude=float(lat),
        longitude=float(lon),
        source=source,
        accuracy_meters=accuracy_meters,
        timestamp=time.time(),
        ok=True,
        message=message,
    )


# ------------------------------------------------------------------
# Strategy 1: Browser GPS
# ------------------------------------------------------------------

def parse_browser_coords(lat_str: str, lon_str: str, acc_str: str = "") -> LocationResult:
    """Build a LocationResult from coordinates provided by the browser's
    Geolocation API (passed in as strings from a query parameter).

    Args:
        lat_str:  latitude string, e.g. "27.7172"
        lon_str:  longitude string, e.g. "85.3240"
        acc_str:  accuracy in metres (optional), e.g. "15.3"

    Returns:
        LocationResult with source=SOURCE_BROWSER, or an error result
        if the strings cannot be parsed.
    """
    try:
        lat = float(lat_str)
        lon = float(lon_str)
    except (ValueError, TypeError):
        return _error_result("Invalid browser GPS coordinates received.")

    if not (-90.0 <= lat <= 90.0) or not (-180.0 <= lon <= 180.0):
        return _error_result("Browser GPS coordinates out of valid range.")

    acc: Optional[float] = None
    try:
        acc = float(acc_str) if acc_str else None
    except (ValueError, TypeError):
        acc = None

    return _ok_result(
        lat, lon,
        source=SOURCE_BROWSER,
        accuracy_meters=acc,
        message="Coordinates from browser navigator.geolocation.",
    )


# ------------------------------------------------------------------
# Strategy 2: IP Geolocation (fallback)
# ------------------------------------------------------------------

def _fetch(url: str, timeout: float) -> Optional[dict]:
    with urllib.request.urlopen(url, timeout=timeout) as response:
        return json.loads(response.read().decode("utf-8"))


def _parse_ipapi(data: dict) -> Optional[LocationResult]:
    """Parse an ip-api.com response."""
    if "status" not in data:
        return None  # not an ip-api.com payload
    if data.get("status") != "success":
        return _error_result(data.get("message", "IP location lookup failed."))
    return _ok_result(
        data["lat"], data["lon"],
        source=SOURCE_IP,
        message=(
            f"IP-based estimate for {data.get('city', '?')}, "
            f"{data.get('regionName', '?')}, {data.get('country', '?')}. "
            "Accuracy is city-level, not street-level."
        ),
    )


def _parse_ipapico(data: dict) -> Optional[LocationResult]:
    """Parse an ipapi.co response."""
    if "latitude" not in data and "error" not in data:
        return None  # not an ipapi.co payload
    if data.get("error") or "latitude" not in data:
        return _error_result(data.get("reason", "IP location lookup failed."))
    return _ok_result(
        data["latitude"], data["longitude"],
        source=SOURCE_IP,
        message=(
            f"IP-based estimate for {data.get('city', '?')}, "
            f"{data.get('region', '?')}, {data.get('country_name', '?')}. "
            "Accuracy is city-level, not street-level."
        ),
    )


def get_location_ip(timeout: float = TIMEOUT_SECONDS) -> LocationResult:
    """Return the current approximate location via IP geolocation, or a
    clear error.

    Never raises: any network/service failure becomes a LocationResult
    with ``ok=False``.
    """
    last_error = "no services tried"
    for name, url in _IP_SERVICES:
        try:
            data = _fetch(url, timeout)
        except Exception as exc:
            last_error = f"{name}: {exc.__class__.__name__}"
            continue

        if not isinstance(data, dict):
            last_error = f"{name}: unexpected response format"
            continue

        result = _parse_ipapi(data) if "ip-api.com" in name else _parse_ipapico(data)
        if result is not None:
            return result

    return _error_result(f"All IP location services failed ({last_error}).")


# ------------------------------------------------------------------
# Legacy shim — kept so old call-sites still work
# ------------------------------------------------------------------

def get_location(timeout: float = TIMEOUT_SECONDS) -> LocationResult:
    """Backwards-compatible wrapper: tries IP geolocation.

    Prefer calling ``get_location_ip()`` directly in new code, or using
    the browser GPS path via ``parse_browser_coords()``.
    """
    return get_location_ip(timeout=timeout)