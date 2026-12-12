# 从虚构商城商品清单生成 500 条可重复的 SQL 种子数据。
$ErrorActionPreference = 'Stop'
$configPath = Join-Path $PSScriptRoot 'demo-catalog-categories.json'
$categories = Get-Content -LiteralPath $configPath -Raw -Encoding UTF8 | ConvertFrom-Json
if ($categories.Count -ne 10) { throw 'Expected exactly 10 categories' }

$lines = [System.Collections.Generic.List[string]]::new()
$lines.Add('-- 由 scripts/generate-demo-catalog.ps1 生成；名称、价格、库存均为虚构测试数据。')
$id = 0
foreach ($category in $categories) {
    if ($category.items.Count -ne 10 -or $category.variants.Count -ne 5) {
        throw "Each category needs 10 item types and 5 variants: $($category.code)"
    }
    $lines.Add("INSERT INTO demo_product_category (category_code, display_name) VALUES ('$($category.code)', '$($category.name)');")
}
foreach ($category in $categories) {
    foreach ($item in $category.items) {
        for ($variantIndex = 0; $variantIndex -lt 5; $variantIndex++) {
            $id++
            $sku = 'SHOP-{0:D4}' -f $id
            $productName = "$($item.name) $($category.variants[$variantIndex])".Replace("'", "''")
            $priceCents = [int]$item.priceCents + $variantIndex * [int]$category.variantStepCents
            $stock = if ($id % 37 -eq 0) { 0 } else { 5 + (($id * 13) % 120) }
            $active = if ($id % 61 -eq 0) { 'FALSE' } else { 'TRUE' }
            $lines.Add("INSERT INTO demo_product (sku, product_family, category_code, display_name, billing_unit, current_price_cents, currency, inventory_mode, stock_quantity, active) VALUES ('$sku', 'marketplace', '$($category.code)', '$productName', 'ITEM', $priceCents, 'CNY', 'LIMITED', $stock, $active);")
        }
    }
}
if ($id -ne 500) { throw "Expected 500 products, generated $id" }
$destination = Join-Path $PSScriptRoot '..\src\main\resources\demo-db\catalog-seed.sql'
[System.IO.File]::WriteAllLines([System.IO.Path]::GetFullPath($destination), $lines, [System.Text.UTF8Encoding]::new($false))
Write-Output "Generated $id marketplace products in $destination"
