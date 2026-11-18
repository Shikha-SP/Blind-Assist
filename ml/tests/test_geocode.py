"""Unit tests for src/geocode.py. Run with pytest from the project root."""

import json
import socket
import sys
import unittest
from pathlib import Path
from unittest import mock

sys.path.insert(0, str(Path(__file__).resolve().parent.parent / "src"))

from geocode import PlaceResult, _error_result, reverse_geocode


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


class GeocodeSuccessTest(unittest.TestCase):
    @mock.patch(
        "urllib.request.urlopen",
        return_value=_json_resp(
            {
                "display_name": "10 Downing Street, London, UK",
                "address": {"road": "Downing Street", "city": "London"},
            }
        ),
    )
    def test_prefers_specific_address_part(self, urlopen):
        result = reverse_geocode(51.5, -0.1)
        self.assertTrue(result.ok)
        # Street and area are combined into one short, speakable name.
        self.assertEqual(result.name, "Downing Street, London")
        self.assertEqual(result.street, "Downing Street")
        self.assertEqual(result.area, "London")
        urlopen.assert_called_once()
        # Nominatim's usage policy requires a descriptive User-Agent.
        # urllib.request.Request title-cases this to "User-agent".
        request = urlopen.call_args[0][0]
        self.assertIn("User-agent", request.headers)

    @mock.patch(
        "urllib.request.urlopen",
        return_value=_json_resp({"display_name": "Somewhere, Nowhere", "address": {}}),
    )
    def test_falls_back_to_display_name(self, urlopen):
        result = reverse_geocode(0.0, 0.0)
        self.assertTrue(result.ok)
        self.assertEqual(result.name, "Somewhere, Nowhere")


class GeocodeFailureTest(unittest.TestCase):
    @mock.patch(
        "urllib.request.urlopen",
        return_value=_json_resp({"error": "Unable to geocode"}),
    )
    def test_service_error_is_graceful(self, urlopen):
        result = reverse_geocode(0.0, 0.0)
        self.assertFalse(result.ok)
        self.assertIsNone(result.name)
        self.assertIn("Unable to geocode", result.message)

    @mock.patch(
        "urllib.request.urlopen",
        return_value=_json_resp({"address": {}}),
    )
    def test_no_name_found_is_graceful(self, urlopen):
        result = reverse_geocode(0.0, 0.0)
        self.assertFalse(result.ok)
        self.assertIn("no place found", result.message.lower())

    @mock.patch("urllib.request.urlopen", side_effect=socket.timeout("timed out"))
    def test_network_failure_never_raises(self, urlopen):
        result = reverse_geocode(0.0, 0.0)
        self.assertFalse(result.ok)
        self.assertIn("timeout", result.message.lower())


class GeocodeDisplayTest(unittest.TestCase):
    def test_display_ok_and_error(self):
        ok = PlaceResult(
            name="Downing Street", poi=None, street="Downing Street",
            area=None, country=None, ok=True, message="ok",
        )
        self.assertEqual(ok.display(), "Downing Street")
        self.assertEqual(ok.spoken(), "near Downing Street")
        self.assertIn("Place name unavailable", _error_result("boom").display())


if __name__ == "__main__":
    unittest.main()
