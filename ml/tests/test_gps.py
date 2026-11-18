import json
import socket
import sys
import unittest
from pathlib import Path
from unittest import mock

sys.path.insert(0, str(Path(__file__).resolve().parent.parent / "src"))

from gps import (
    SOURCE_BROWSER,
    SOURCE_IP,
    LocationResult,
    _error_result,
    get_location,
    parse_browser_coords,
)


class _FakeResponse:
    def __init__(self, payload: bytes):
        self._payload = payload

    def __enter__(self):
        return self

    def __exit__(self, *args):
        return False

    def read(self) -> bytes:
        return self._payload


def _json_resp(obj) -> _FakeResponse:
    return _FakeResponse(json.dumps(obj).encode("utf-8"))


def _junk_resp() -> _FakeResponse:
    return _FakeResponse(b"<html>not json at all</html>")


class GpsSuccessTest(unittest.TestCase):
    @mock.patch(
        "urllib.request.urlopen",
        return_value=_json_resp(
            {"status": "success", "lat": 28.61, "lon": 77.21, "query": "1.2.3.4"}
        ),
    )
    def test_ip_api_success(self, urlopen):
        result = get_location()
        self.assertTrue(result.ok)
        self.assertAlmostEqual(result.latitude, 28.61)
        self.assertAlmostEqual(result.longitude, 77.21)
        self.assertEqual(result.source, SOURCE_IP)
        self.assertTrue(result.is_ip_based())
        urlopen.assert_called_once()

    @mock.patch(
        "urllib.request.urlopen",
        return_value=_json_resp({"latitude": 48.85, "longitude": 2.35}),
    )
    def test_fallback_service_ipapi_co(self, urlopen):
        result = get_location()
        self.assertTrue(result.ok)
        self.assertAlmostEqual(result.latitude, 48.85)
        self.assertAlmostEqual(result.longitude, 2.35)


class GpsFailureTest(unittest.TestCase):
    @mock.patch(
        "urllib.request.urlopen",
        return_value=_json_resp({"status": "fail", "message": "private range"}),
    )
    def test_ip_api_reports_failure(self, urlopen):
        result = get_location()
        self.assertFalse(result.ok)
        self.assertIsNone(result.latitude)
        self.assertIn("private range", result.message)

    @mock.patch(
        "urllib.request.urlopen",
        side_effect=[socket.gaierror("offline"), socket.gaierror("offline")],
    )
    def test_all_services_unreachable_is_graceful(self, urlopen):
        result = get_location()
        self.assertFalse(result.ok)
        self.assertIsNone(result.latitude)
        self.assertIn("All IP location services failed", result.message)

    @mock.patch(
        "urllib.request.urlopen",
        side_effect=[_junk_resp(), socket.timeout("timed out")],
    )
    def test_junk_response_then_timeout(self, urlopen):
        result = get_location()
        self.assertFalse(result.ok)
        self.assertIn("All IP location services failed", result.message)


class GpsDisplayTest(unittest.TestCase):
    def test_display_ok_and_error(self):
        ok = LocationResult(
            latitude=1.5,
            longitude=-2.5,
            source=SOURCE_IP,
            accuracy_meters=None,
            timestamp=0,
            ok=True,
            message="IP-based estimate.",
        )
        self.assertIn("1.50000, -2.50000", ok.display())
        self.assertIn("Location unavailable", _error_result("boom").display())



class BrowserCoordsTest(unittest.TestCase):
    def test_valid_coordinates(self):
        result = parse_browser_coords("27.7172", "85.3240", "12.5")
        self.assertTrue(result.ok)
        self.assertTrue(result.is_browser_gps())
        self.assertEqual(result.source, SOURCE_BROWSER)
        self.assertAlmostEqual(result.latitude, 27.7172)
        self.assertAlmostEqual(result.accuracy_meters, 12.5)

    def test_missing_accuracy_is_allowed(self):
        result = parse_browser_coords("27.7", "85.3")
        self.assertTrue(result.ok)
        self.assertIsNone(result.accuracy_meters)

    def test_garbage_and_out_of_range_are_rejected(self):
        self.assertFalse(parse_browser_coords("abc", "85.3").ok)
        self.assertFalse(parse_browser_coords("91", "85.3").ok)
        self.assertFalse(parse_browser_coords("27.7", "181").ok)


if __name__ == "__main__":
    unittest.main()