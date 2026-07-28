"""Test import setup for the AI application package."""

import sys
from pathlib import Path


AI_DIRECTORY = Path(__file__).resolve().parents[1]
if str(AI_DIRECTORY) not in sys.path:
    sys.path.insert(0, str(AI_DIRECTORY))
