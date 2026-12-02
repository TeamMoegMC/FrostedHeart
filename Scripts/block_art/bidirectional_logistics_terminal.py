"""Bidirectional logistics terminal; the look shared by the three terminals is described in terminals.py."""
import terminals

NAME = "bidirectional_logistics_terminal"
DIR = terminals.DIR
WALL = True
TEXTURES = terminals.textures("bidirectional")
STATES = terminals.states(NAME)


def models():
    return terminals.models(NAME, "bidirectional")


def blockstate():
    return terminals.blockstate(NAME)
