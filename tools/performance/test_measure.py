import unittest

from measure import frame_delta, graphics, parse


def record(status="Discharging", usb="0", current="200", voltage="4000000"):
    return (f"point 10.00 {status} {current} {voltage} 6000000 250 80 {usb} "
            "220000000 500 1000 40 20000000 0\n"
            "proc 301 300 800 1 app\n"
            "load cpu 100 400\n")


def series(end):
    return ("meta 301 100 4096 10.00\n" + record()
            + end.replace("10.00", "11.00").replace("301 300", "301 350")
            .replace("100 400", "120 480"))


class SamplerTest(unittest.TestCase):
    def test_power_requires_explicit_units_direction_and_real_discharge(self):
        for point, unit, sign in [
            (record(), None, None), (record(), "mA", -1), (record("Charging"), "mA", 1),
            (record(usb="1"), "mA", 1), (record(current="NA"), "mA", 1),
            (record(voltage="4000"), "mA", 1),
        ]:
            with self.subTest(point=point, unit=unit):
                _, result = parse(series(point), [], unit, sign)
                self.assertFalse(result["valid_power"])
                self.assertNotIn("avg_W", result)

    def test_verified_units_sampling_and_residency(self):
        data = series(record(current="300"))
        rows, result = parse(data, [], "mA", 1, voltage_factor=2)
        self.assertAlmostEqual(result["energy_J"], 2.0)
        self.assertAlmostEqual(result["peak_W"], 2.4)
        self.assertAlmostEqual(result["app_pct"], 50)
        self.assertAlmostEqual(rows[1]["cpu_pct"], 20)
        self.assertAlmostEqual(rows[1]["gpu_busy_pct"], 50)
        microamps = data.replace("200 4000000", "-200000 4000000").replace("300 4000000", "-300000 4000000")
        self.assertAlmostEqual(parse(microamps, [], "uA", -1)[1]["avg_W"], 1.0)

    def test_frame_histogram_uses_only_increment_without_reset(self):
        first = graphics("Total frames rendered: 21\nJanky frames: 2\nHISTOGRAM: 5ms=20 15ms=1")
        last = graphics("Total frames rendered: 31\nJanky frames: 3\nHISTOGRAM: 5ms=29 15ms=2")
        diff = frame_delta(first, last)
        self.assertEqual((diff["total"], diff["janky"], diff["p95_ms"]), (10, 1, 15))
        self.assertEqual(frame_delta(last, first), {})


if __name__ == "__main__":
    unittest.main()
