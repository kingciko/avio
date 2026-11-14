# AVIO — Brand & App Asset Package

**Brand:** AVIO  
**Claim:** ONE PLAYER. ALL ENTERTAINMENT.  
**Font recommendation:** Manrope  
**Background:** Anthracite `#24272D`  
**Default accent:** Cyan `#00C8F0`

## Package contents
- `01_Logo`: transparent SVG/PNG wordmarks, claim and logo lockup.
- `02_App_Icon`: standalone app symbol and common raster sizes.
- `03_Android_Adaptive_Icon`: adaptive foreground, background and monochrome icon.
- `04_Header`: transparent header and anthracite preview.
- `05_Symbol_Variants`: monochrome and accent-color variants.
- `06_Previews`: generated visual direction boards.
- `docs`: brand guide and Android theme notes.

## Dynamic accent behavior
The AVIO symbol has five stripes. Only stripe 1, 3 and 5 are accent-colored; stripe 2 and 4 remain silver. The SVG source uses a CSS accent token. For native Android runtime tinting, keep the five paths as separate vector layers.

## Important production note
The SVGs are clean editable vector source assets for the logo geometry and typography. PNGs are transparent where appropriate. The generated brand boards are visual references, not individual production assets. Check the exported assets in the target Android launcher and store listing before release.
