import { afterEach, expect, it, vi } from "vite-plus/test";
import { setVehicleMarker } from "./vehicle-marker";

afterEach(() => {
    vi.unstubAllGlobals();
});

it("shares the thumbnail with the detached marker and restores the plain arrow", () => {
    const props = new Map<string, string>();
    const classes = new Set<string>();
    vi.stubGlobal("document", {
        documentElement: {
            classList: { add: classes.add.bind(classes), remove: classes.delete.bind(classes) },
            style: { setProperty: props.set.bind(props), removeProperty: props.delete.bind(props) },
        },
    });
    setVehicleMarker("iVBORw0KGgo=");
    expect(classes.has("vehicle")).toBe(true);
    expect(props.get("--vehicle-image")).toBe('url("data:image/png;base64,iVBORw0KGgo=")');
    expect(props.get("--vehicle-scale")).toBe("1");
    setVehicleMarker("iVBORw0KGgo=", true);
    expect(props.get("--vehicle-scale")).toBe("0.5");
    setVehicleMarker("");
    expect(classes.has("vehicle")).toBe(false);
    expect(props.size).toBe(0);
    setVehicleMarker('a");url("https://example.org');
    expect(props.size).toBe(0);
});
