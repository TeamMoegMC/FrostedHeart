"""Shipping terminal; the look shared by the three terminals is described in terminals.py."""
import terminals

NAME = "shipping_terminal"
DIR = terminals.DIR
WALL = True
TEXTURES = terminals.textures("shipping")
STATES = terminals.states(NAME)


def models():
    return terminals.models(NAME, "shipping")


def blockstate():
    return terminals.blockstate(NAME)
