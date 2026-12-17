// Vite lowers syntax for the Android 10 WebView. These APIs also need a
// runtime implementation in both the page and MapLibre's worker.
import "core-js/modules/es.global-this.js";
import "core-js/modules/es.object.has-own.js";
import "core-js/modules/es.promise.all-settled.js";
import "core-js/modules/es.string.replace-all.js";
