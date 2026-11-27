# SPDX-License-Identifier: MIT
# DisplayConfig approach adapted from joonhoekim/tb323fu-linux's tb323fu-autorotate.
#
# TB321FU: SensorProxy is 90° CW ahead of the landscape-primary panel.
# Apply transform (sensor + 1) mod 4.
import sys

from gi.repository import Gio, GLib

SENSOR = "net.hadess.SensorProxy"
SENSOR_PATH = "/net/hadess/SensorProxy"
DISPLAY = "org.gnome.Mutter.DisplayConfig"
DISPLAY_PATH = "/org/gnome/Mutter/DisplayConfig"
TRANSFORMS = {"normal": 1, "left-up": 2, "bottom-up": 3, "right-up": 0}

system = Gio.bus_get_sync(Gio.BusType.SYSTEM)
session = Gio.bus_get_sync(Gio.BusType.SESSION)
lock = Gio.Settings.new("org.gnome.settings-daemon.peripherals.touchscreen")
pending = 0
sensor_present = False


def call(bus, name, path, method, args=None, interface=None):
    return bus.call_sync(name, path, interface or name, method, args, None,
                         Gio.DBusCallFlags.NONE, 2000, None).unpack()


def prop(bus, name, path, key):
    return call(bus, name, path, "Get", GLib.Variant("(ss)", (name, key)),
                "org.freedesktop.DBus.Properties")[0]


def apply():
    global pending
    pending = 0
    if not sensor_present or lock.get_boolean("orientation-lock"):
        return GLib.SOURCE_REMOVE

    try:
        if prop(session, DISPLAY, DISPLAY_PATH, "PanelOrientationManaged"):
            return GLib.SOURCE_REMOVE
        transform = TRANSFORMS.get(prop(system, SENSOR, SENSOR_PATH, "AccelerometerOrientation"))
        if transform is None:
            return GLib.SOURCE_REMOVE

        serial, monitors, logical, properties = call(session, DISPLAY, DISPLAY_PATH, "GetCurrentState")
        if len(logical) != 1 or len(logical[0][5]) != 1:
            return GLib.SOURCE_REMOVE
        x, y, scale, current, primary, outputs, _ = logical[0]
        connector = outputs[0][0]
        if current == transform:
            return GLib.SOURCE_REMOVE
        for spec, modes, attributes in monitors:
            if spec[0] != connector or not attributes.get("is-builtin"):
                continue
            mode = next((m[0] for m in modes if m[6].get("is-current")), None)
            if mode:
                options = {}
                if "layout-mode" in properties:
                    options["layout-mode"] = GLib.Variant("u", properties["layout-mode"])
                call(session, DISPLAY, DISPLAY_PATH, "ApplyMonitorsConfig",
                     GLib.Variant("(uua(iiduba(ssa{sv}))a{sv})",
                                  (serial, 1, [(x, y, scale, transform, primary,
                                                 [(connector, mode, {})])], options)))
            break
    except GLib.Error as err:
        print(f"Kirby auto-rotate: {err.message}", file=sys.stderr)
    return GLib.SOURCE_REMOVE


def schedule(*_args):
    global pending
    if pending:
        GLib.source_remove(pending)
    pending = GLib.timeout_add(500, apply)


def appeared(*_args):
    global sensor_present
    try:
        call(system, SENSOR, SENSOR_PATH, "ClaimAccelerometer")
    except GLib.Error as err:
        print(f"Kirby auto-rotate: {err.message}", file=sys.stderr)
        return
    sensor_present = True
    schedule()


def vanished(*_args):
    global sensor_present
    sensor_present = False


def properties_changed(_bus, _sender, _path, _iface, _signal, params, *_args):
    _, changed, invalidated = params.unpack()
    if "AccelerometerOrientation" in changed or "AccelerometerOrientation" in invalidated:
        schedule()


system.signal_subscribe(SENSOR, "org.freedesktop.DBus.Properties", "PropertiesChanged",
                        SENSOR_PATH, SENSOR, Gio.DBusSignalFlags.NONE, properties_changed)
session.signal_subscribe(DISPLAY, "org.freedesktop.DBus.Properties", "PropertiesChanged",
                         DISPLAY_PATH, DISPLAY, Gio.DBusSignalFlags.NONE, schedule)
lock.connect("changed::orientation-lock", schedule)
Gio.bus_watch_name_on_connection(system, SENSOR, Gio.BusNameWatcherFlags.NONE, appeared, vanished)
GLib.MainLoop().run()
