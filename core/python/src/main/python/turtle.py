"""
Pure-Python turtle graphics bridge for Chaquopy / PyForge.

Because Chaquopy omits tkinter/turtle on Android, this module implements the
standard turtle drawing API and streams vector draw commands as JSON events to
PyForge's native Jetpack Compose Canvas Turtle Viewer sheet.
"""

from __future__ import annotations

import math

import pyforge_runtime


class _ScreenState:
    def __init__(self):
        self.bg_color = "#0B0D10"
        self.title_text = "Turtle Canvas"

    def bgcolor(self, color: str | None = None):
        if color is None:
            return self.bg_color
        self.bg_color = str(color)
        pyforge_runtime.emit_event("turtle_cmd", {"op": "bgcolor", "color": self.bg_color})
        return self.bg_color

    def title(self, titlestring: str):
        self.title_text = str(titlestring)
        pyforge_runtime.emit_event("turtle_cmd", {"op": "title", "text": self.title_text})

    def setup(self, width: int = 600, height: int = 600, startx=None, starty=None):
        pyforge_runtime.emit_event("turtle_cmd", {"op": "setup", "width": width, "height": height})

    def clear(self):
        pyforge_runtime.emit_event("turtle_cmd", {"op": "clear"})

    def tracer(self, *args, **kwargs):
        return None

    def update(self):
        return None

    def exitonclick(self):
        pyforge_runtime.emit_event("turtle_cmd", {"op": "done"})

    def mainloop(self):
        pyforge_runtime.emit_event("turtle_cmd", {"op": "done"})


_default_screen = _ScreenState()


def Screen() -> _ScreenState:
    return _default_screen


class Turtle:
    def __init__(self):
        self._x = 0.0
        self._y = 0.0
        self._heading = 0.0  # degrees, 0 = east
        self._pen_down = True
        self._pen_color = "#22D3EE"
        self._fill_color = "#22D3EE44"
        self._pen_size = 2.0
        self._speed = 6
        self._filling = False
        self._fill_points: list[list[float]] = []
        self._visible = True
        pyforge_runtime.emit_event("turtle_cmd", {"op": "init"})

    def _emit_move(self, nx: float, ny: float):
        if self._pen_down:
            pyforge_runtime.emit_event(
                "turtle_cmd",
                {
                    "op": "line",
                    "x1": self._x,
                    "y1": self._y,
                    "x2": nx,
                    "y2": ny,
                    "color": self._pen_color,
                    "width": self._pen_size,
                },
            )
        self._x = nx
        self._y = ny
        if self._filling:
            self._fill_points.append([nx, ny])
        pyforge_runtime.emit_event(
            "turtle_cmd",
            {"op": "pose", "x": self._x, "y": self._y, "heading": self._heading, "visible": self._visible},
        )

    def forward(self, distance: float):
        rad = math.radians(self._heading)
        self._emit_move(self._x + math.cos(rad) * distance, self._y + math.sin(rad) * distance)

    fd = forward

    def backward(self, distance: float):
        self.forward(-distance)

    bk = backward
    back = backward

    def left(self, angle: float):
        self._heading = (self._heading + angle) % 360.0

    lt = left

    def right(self, angle: float):
        self._heading = (self._heading - angle) % 360.0

    rt = right

    def setheading(self, to_angle: float):
        self._heading = float(to_angle) % 360.0

    seth = setheading

    def goto(self, x: float, y: float | None = None):
        if y is None and isinstance(x, (tuple, list)):
            x, y = x[0], x[1]
        self._emit_move(float(x), float(y or 0.0))

    setpos = goto
    setposition = goto

    def home(self):
        self._emit_move(0.0, 0.0)
        self._heading = 0.0

    def penup(self):
        self._pen_down = False

    pu = penup
    up = penup

    def pendown(self):
        self._pen_down = True

    pd = pendown
    down = pendown

    def pensize(self, width: float | None = None):
        if width is None:
            return self._pen_size
        self._pen_size = float(width)

    width = pensize

    def speed(self, speed_val=None):
        if speed_val is None:
            return self._speed
        self._speed = speed_val

    def pencolor(self, *args):
        if not args:
            return self._pen_color
        self._pen_color = _format_color(args)
        return self._pen_color

    def fillcolor(self, *args):
        if not args:
            return self._fill_color
        self._fill_color = _format_color(args)
        return self._fill_color

    def color(self, *args):
        if not args:
            return self._pen_color, self._fill_color
        if len(args) == 2 and all(isinstance(a, str) for a in args):
            self._pen_color = args[0]
            self._fill_color = args[1]
        else:
            c = _format_color(args)
            self._pen_color = c
            self._fill_color = c

    def begin_fill(self):
        self._filling = True
        self._fill_points = [[self._x, self._y]]

    def end_fill(self):
        if self._filling and len(self._fill_points) >= 3:
            pyforge_runtime.emit_event(
                "turtle_cmd",
                {"op": "fill", "points": self._fill_points, "color": self._fill_color},
            )
        self._filling = False
        self._fill_points = []

    def circle(self, radius: float, extent: float | None = None, steps: int | None = None):
        arc = 360.0 if extent is None else float(extent)
        n = int(steps) if steps is not None else max(12, int(abs(arc) / 6.0))
        step_angle = arc / n
        step_len = 2.0 * math.pi * radius * (step_angle / 360.0)
        for _ in range(n):
            self.left(step_angle / 2.0)
            self.forward(step_len)
            self.left(step_angle / 2.0)

    def dot(self, size: float | None = None, *color):
        r = (size if size is not None else max(self._pen_size + 4.0, 2.0 * self._pen_size)) / 2.0
        c = _format_color(color) if color else self._pen_color
        pyforge_runtime.emit_event(
            "turtle_cmd",
            {"op": "dot", "x": self._x, "y": self._y, "radius": r, "color": c},
        )

    def write(self, arg, move: bool = False, align: str = "left", font=("JetBrains Mono", 12, "normal")):
        pyforge_runtime.emit_event(
            "turtle_cmd",
            {
                "op": "text",
                "x": self._x,
                "y": self._y,
                "text": str(arg),
                "color": self._pen_color,
                "size": float(font[1]) if len(font) >= 2 else 12.0,
            },
        )

    def hideturtle(self):
        self._visible = False

    ht = hideturtle

    def showturtle(self):
        self._visible = True

    st = showturtle

    def clear(self):
        pyforge_runtime.emit_event("turtle_cmd", {"op": "clear"})

    def reset(self):
        self._x = 0.0
        self._y = 0.0
        self._heading = 0.0
        self._pen_down = True
        self._pen_color = "#22D3EE"
        self._pen_size = 2.0
        self._filling = False
        self._fill_points = []
        self.clear()

    def position(self):
        return (self._x, self._y)

    pos = position

    def xcor(self):
        return self._x

    def ycor(self):
        return self._y

    def heading(self):
        return self._heading


def _format_color(args) -> str:
    if len(args) == 1:
        val = args[0]
        if isinstance(val, str):
            return val
        if isinstance(val, (tuple, list)) and len(val) == 3:
            args = tuple(val)
    if len(args) == 3:
        r, g, b = args
        if all(isinstance(v, float) and 0.0 <= v <= 1.0 for v in (r, g, b)):
            r, g, b = int(r * 255), int(g * 255), int(b * 255)
        return f"#{int(r) & 255:02X}{int(g) & 255:02X}{int(b) & 255:02X}"
    return "#22D3EE"


_default_turtle: Turtle | None = None


def _t() -> Turtle:
    global _default_turtle
    if _default_turtle is None:
        _default_turtle = Turtle()
    return _default_turtle


forward = fd = lambda d: _t().forward(d)
backward = bk = back = lambda d: _t().backward(d)
left = lt = lambda a: _t().left(a)
right = rt = lambda a: _t().right(a)
setheading = seth = lambda a: _t().setheading(a)
goto = setpos = setposition = lambda x, y=None: _t().goto(x, y)
home = lambda: _t().home()
penup = pu = up = lambda: _t().penup()
pendown = pd = down = lambda: _t().pendown()
pensize = width = lambda w=None: _t().pensize(w)
speed = lambda s=None: _t().speed(s)
pencolor = lambda *a: _t().pencolor(*a)
fillcolor = lambda *a: _t().fillcolor(*a)
color = lambda *a: _t().color(*a)
begin_fill = lambda: _t().begin_fill()
end_fill = lambda: _t().end_fill()
circle = lambda r, extent=None, steps=None: _t().circle(r, extent, steps)
dot = lambda size=None, *c: _t().dot(size, *c)
write = lambda arg, move=False, align="left", font=("JetBrains Mono", 12, "normal"): _t().write(arg, move, align, font)
hideturtle = ht = lambda: _t().hideturtle()
showturtle = st = lambda: _t().showturtle()
clear = lambda: _t().clear()
reset = lambda: _t().reset()
bgcolor = lambda c=None: _default_screen.bgcolor(c)
title = lambda s: _default_screen.title(s)
setup = lambda *a, **kw: _default_screen.setup(*a, **kw)
tracer = lambda *a, **kw: _default_screen.tracer(*a, **kw)
update = lambda: _default_screen.update()
exitonclick = lambda: _default_screen.exitonclick()
done = mainloop = lambda: _default_screen.mainloop()
