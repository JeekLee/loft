"""Music gear: turntable, record crate, studio desk set, monitor speaker,
pop-filter mic, hanging headphones."""

from __future__ import annotations

from ..grid import Canvas
from .base import Prop, part, place

SLEEVES = ("PINK", "VIOLET", "AMBER", "MINT", "SKY")


def turntable() -> Canvas:
    """Turntable on a low cabinet: the hall's ``nowPlaying`` spot."""
    d = part(28, 24)
    d.rect(0, 8, 27, 23, "OUTLINE_WARM")  # cabinet
    d.rect(2, 10, 25, 21, "WOOD_3")
    d.vline(13, 10, 21, "OUTLINE_WARM")
    d.px(11, 16, "GOLD_PALE")
    d.px(15, 16, "GOLD_PALE")
    d.rect(1, 0, 26, 7, "GREY_2")  # deck
    d.rect(4, 1, 15, 6, "INK", cut=2)  # platter
    d.rect(8, 3, 11, 4, "PINK")  # label
    d.rect(19, 2, 20, 6, "GREY_9")  # tone arm
    d.px(23, 2, "LED_GREEN")
    return place(d, 32, 32)


def record_crate() -> Canvas:
    d = part(24, 16)
    d.rect(0, 6, 23, 15, "WOOD_9")
    d.rect(1, 7, 22, 8, "WOOD_10")
    for i, x in enumerate(range(2, 22, 3)):
        d.rect(x, 0, x + 2, 7, SLEEVES[i % len(SLEEVES)])
    return place(d, 32, 32)


def desk_set() -> Canvas:
    """Desk with laptop, MIDI keyboard, drum pads and a mug (one sprite)."""
    w = 94
    d = part(w, 34)
    d.rect(0, 14, w - 1, 22, "GREY_3")  # top
    d.rect(0, 23, w - 1, 25, "GREY_2")  # front edge
    for x in (2, w - 5):
        d.rect(x, 26, x + 2, 33, "GREY_9")  # legs
    d.rect(2, 30, w - 3, 31, "GREY_9")  # crossbar
    d.rect(34, 1, 59, 13, "GREY_4")  # laptop lid
    d.rect(36, 3, 57, 12, "GLASS_1")
    d.rect(38, 5, 46, 6, "GLASS_3")
    d.hline(38, 52, 8, "SCREEN_BLUE")
    d.hline(38, 48, 10, "SCREEN_BLUE")
    d.rect(32, 14, 61, 17, "GREY_10")  # laptop base
    d.rect(6, 15, 30, 21, "GREY_14")  # MIDI keyboard
    for x in range(7, 30, 3):
        d.vline(x, 15, 18, "GREY_1")
    d.hline(6, 30, 15, "GREY_3")
    d.rect(66, 15, 86, 21, "GREY_4")  # pad controller
    for x, col in zip(
        range(68, 85, 4), ("RED", "AMBER", "LED_GREEN", "SKY", "MAGENTA"), strict=True
    ):
        d.rect(x, 17, x + 2, 19, col)
    d.rect(89, 14, 92, 18, "BONE")  # mug
    return place(d, 96, 64)


def monitor_speaker() -> Canvas:
    d = part(12, 38)
    d.rect(0, 0, 11, 15, "GREY_1")
    d.rect(4, 2, 7, 4, "GREY_6")  # tweeter
    d.rect(2, 7, 9, 13, "GREY_5", cut=2)  # woofer
    d.rect(4, 9, 7, 11, "BOOK_RUST", cut=1)
    d.rect(5, 16, 6, 35, "GREY_9")  # stand
    d.rect(1, 36, 10, 37, "GREY_3")
    return place(d, 32, 64)


def pop_filter_mic() -> Canvas:
    d = part(20, 34)
    d.rect(16, 0, 17, 31, "GREY_5")  # boom stand, above the capsule
    d.hline(12, 16, 10, "GREY_9")
    d.rect(6, 32, 17, 33, "GREY_2")  # base
    d.rect(9, 10, 14, 19, "GREY_10", cut=2)  # condenser mic
    for y in range(11, 19, 2):
        d.hline(10, 13, y, "GREY_8")
    for y in range(14, 27):  # pop filter: dark ring, see-through mesh
        for x in range(0, 9):
            e = (x - 4) ** 2 * 36 + (y - 20) ** 2 * 16  # <= 576 inside the ellipse
            if e <= 576:
                if e > 403:
                    d.px(x, y, "GREY_2")
                elif (x + y) % 2 == 0:
                    d.px(x, y, "GREY_6")
    d.hline(8, 16, 20, "GREY_9")  # gooseneck
    return place(d, 32, 64)


def headphones() -> Canvas:
    """Headphones hanging on a wall hook (booth wall)."""
    d = part(16, 14)
    d.rect(7, 0, 8, 1, "GREY_9")  # hook
    d.rect(2, 2, 13, 4, "GREY_1", cut=1)
    d.rect(1, 4, 2, 10, "GREY_1")
    d.rect(13, 4, 14, 10, "GREY_1")
    d.rect(0, 8, 3, 13, "GREY_4", cut=1)
    d.rect(12, 8, 15, 13, "GREY_4", cut=1)
    return place(d, 32, 32)


TURNTABLE = Prop("turntable", turntable, collides=True)
RECORD_CRATE = Prop("record-crate", record_crate, collides=True)
DESK_SET = Prop("desk-set", desk_set, collides=True)
MONITOR_SPEAKER = Prop("monitor-speaker", monitor_speaker, collides=True)
POP_FILTER_MIC = Prop("pop-filter-mic", pop_filter_mic, collides=True)
HEADPHONES = Prop("headphones", headphones, collides=False, kind="wall-decor", wall_mounted=True)
