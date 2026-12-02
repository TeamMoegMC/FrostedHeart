"""Receiving terminal; the look shared by the three terminals is described in terminals.py."""
import terminals

NAME = "receiving_terminal"
DIR = terminals.DIR
WALL = True
TEXTURES = terminals.textures("receiving")
STATES = terminals.states(NAME)


def models():
    return terminals.models(NAME, "receiving")


def blockstate():
    return terminals.blockstate(NAME)
