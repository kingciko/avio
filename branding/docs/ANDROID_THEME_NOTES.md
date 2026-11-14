# Android Theme Integration Notes

The SVG source is split into five individual stripe paths. The accent is assigned only to paths 1, 3 and 5; paths 2 and 4 use the silver metal gradient.

For dynamic app theming:
1. Read the selected accent color from the app theme settings.
2. Apply it to the SVG accent token or render the five paths as separate vector layers.
3. Keep the two silver paths unchanged.
4. Use a monochrome white version for Android themed icons where required.
5. Keep the adaptive icon foreground transparent and use the separate background layer.

The included SVG is a scalable source reference. Android production integration should use vector drawables or a controlled SVG rendering pipeline; do not flatten the mark if runtime recoloring is required.
