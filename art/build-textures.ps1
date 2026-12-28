$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.Drawing
$target = Join-Path (Split-Path $PSScriptRoot -Parent) 'src/main/resources/assets/airdrop_supply_drops/textures'

function Export-MaterialTile($image, $name, $rect, $size, $filter = 'HighQualityBicubic') {
    $output = [System.Drawing.Bitmap]::new($size, $size)
    $graphics = [System.Drawing.Graphics]::FromImage($output)
    try {
        $graphics.InterpolationMode = $filter
        $graphics.PixelOffsetMode = [System.Drawing.Drawing2D.PixelOffsetMode]::Half
        $graphics.DrawImage($image, [System.Drawing.Rectangle]::new(0,0,$size,$size), $rect, [System.Drawing.GraphicsUnit]::Pixel)
        $path = Join-Path $target ($name + '.png')
        [System.IO.Directory]::CreateDirectory((Split-Path $path -Parent)) | Out-Null
        $output.Save($path, [System.Drawing.Imaging.ImageFormat]::Png)
    } finally {
        $graphics.Dispose()
        $output.Dispose()
    }
}

function Get-AtlasCell($image, $index, $inset) {
    $col = $index % 4
    $row = [Math]::Floor($index / 4)
    $x = [Math]::Round($col * $image.Width / 4)
    $y = [Math]::Round($row * $image.Height / 4)
    $right = [Math]::Round(($col + 1) * $image.Width / 4)
    $bottom = [Math]::Round(($row + 1) * $image.Height / 4)
    return [System.Drawing.Rectangle]::new($x+$inset, $y+$inset, $right-$x-2*$inset, $bottom-$y-2*$inset)
}

$source = [System.Drawing.Bitmap]::new((Join-Path $PSScriptRoot 'source/supply-atlas.png'))
try {
    Export-MaterialTile $source 'entity/aircraft_rubber' (Get-AtlasCell $source 10 2) 128
    Export-MaterialTile $source 'block/crate_latch' (Get-AtlasCell $source 11 2) 128
    Export-MaterialTile $source 'particle/red_smoke' (Get-AtlasCell $source 15 10) 32 NearestNeighbor
} finally { $source.Dispose() }

$glass = [System.Drawing.Bitmap]::new((Join-Path $PSScriptRoot 'source/aircraft-glass-v2.png'))
try {
    Export-MaterialTile $glass 'entity/aircraft_glass' ([System.Drawing.Rectangle]::new(0,0,$glass.Width,$glass.Height)) 128 NearestNeighbor
} finally { $glass.Dispose() }

# Cell 11 is exported with the rest of the item textures by build-signal-tube.py.
$tiles = @('block/crate_wood','block/crate_lid','block/crate_metal','block/crate_rare_metal',
    'block/crate_mineral','block/crate_food','block/crate_tools','block/crate_treasure',
    'entity/canopy_ivory','entity/canopy_red','entity/canopy_cord',$null,
    'entity/aircraft_body','entity/aircraft_frame','entity/aircraft_engine','entity/aircraft_propeller')
$source = [System.Drawing.Bitmap]::new((Join-Path $PSScriptRoot 'source/materials-v3.png'))
try {
    for ($index = 0; $index -lt $tiles.Count; $index++) {
        if ($null -eq $tiles[$index]) { continue }
        $size = if ($tiles[$index] -eq 'entity/aircraft_body') { 256 } else { 128 }
        Export-MaterialTile $source $tiles[$index] (Get-AtlasCell $source $index 3) $size
    }
    # Solid enamel sampled from inside the bread pictogram for the raised tool and gem.
    Export-MaterialTile $source 'block/crate_inlay' ([System.Drawing.Rectangle]::new(401,470,29,29)) 128 NearestNeighbor
} finally { $source.Dispose() }
