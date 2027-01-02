// Installed before the map loads. Changing the marker is independent of GPS
// updates, so it never resets the stale timer or touches the camera.
export function setVehicleMarker(png: string, compact = false): void {
    const root = document.documentElement;
    if (!/^[A-Za-z0-9+/]+={0,2}$/.test(png)) {
        root.classList.remove("vehicle");
        root.style.removeProperty("--vehicle-scale");
        root.style.removeProperty("--vehicle-image");
        return;
    }
    root.style.setProperty("--vehicle-scale", compact ? "0.5" : "1");
    root.style.setProperty("--vehicle-image", `url("data:image/png;base64,${png}")`);
    root.classList.add("vehicle");
}
