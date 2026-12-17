// Chromium 74 exposes a 2D canvas in the WebView but only reports text
// advance. MapLibre's TinySDF also needs the ink bounds for local glyphs.
export function installLegacyGlyphMetrics(): void {
    if (typeof OffscreenCanvas === "undefined") return;

    const scratch = new OffscreenCanvas(1, 1);
    const raster = scratch.getContext("2d");
    if (!raster || Number.isFinite(raster.measureText("M").actualBoundingBoxAscent)) return;

    const prototype = OffscreenCanvasRenderingContext2D.prototype;
    const measure = raster.measureText.bind(raster);
    prototype.measureText = function (this: OffscreenCanvasRenderingContext2D, text: string) {
        raster.font = this.font;
        const metrics = measure(text);
        const fontPx = Number.parseFloat(this.font.match(/\d+(?:\.\d+)?px/)?.[0] ?? "10");
        const origin = Math.ceil(2 * fontPx);
        scratch.width = Math.ceil(metrics.width) + 2 * origin;
        scratch.height = 2 * origin;

        raster.font = this.font;
        raster.textAlign = "left";
        raster.textBaseline = "alphabetic";
        raster.fillText(text, origin, origin);

        const { data, width } = raster.getImageData(0, 0, scratch.width, scratch.height);
        const ink = { left: width, right: -1, top: scratch.height, bottom: -1, alpha: 3 };
        for (; ink.alpha < data.length; ink.alpha += 4) {
            if (!data[ink.alpha]) continue;
            const pixel = (ink.alpha - 3) / 4;
            const x = pixel % width;
            const y = Math.floor(pixel / width);
            ink.left = Math.min(ink.left, x);
            ink.right = Math.max(ink.right, x);
            ink.top = Math.min(ink.top, y);
            ink.bottom = Math.max(ink.bottom, y);
        }

        const hasInk = ink.right >= 0;
        return Object.assign(metrics, {
            actualBoundingBoxLeft: hasInk ? origin - ink.left : 0,
            actualBoundingBoxRight: hasInk ? ink.right + 1 - origin : 0,
            actualBoundingBoxAscent: hasInk ? origin - ink.top : 0,
            actualBoundingBoxDescent: hasInk ? ink.bottom + 1 - origin : 0,
        });
    };
}
