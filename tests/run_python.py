"""Run required Python tests and fail if none ran or any were skipped."""
from pathlib import Path
import sys
import unittest

# Make project modules importable just as with python -m unittest.
sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
result = unittest.main(module=None, exit=False).result
if not result.testsRun:
    sys.exit("No required tests ran")
if result.skipped:
    sys.exit("Required tests were skipped")
sys.exit(not result.wasSuccessful())
