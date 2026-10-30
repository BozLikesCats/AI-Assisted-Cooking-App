param([Parameter(Mandatory = $true)][string]$OutputDirectory)

$ErrorActionPreference = 'Stop'
$root = [IO.Path]::GetFullPath($OutputDirectory)
New-Item -ItemType Directory -Force -Path $root | Out-Null
$base = 'https://www.themealdb.com/api/json/v1/1/'
$records = @{}
$requests = [Collections.Generic.List[object]]::new()

function Get-CatalogResponse([string]$Endpoint, [string]$Name) {
    $path = Join-Path $root ($Name + '.json')
    if (Test-Path -LiteralPath $path) {
        $body = Get-Content -LiteralPath $path -Raw
    } else {
        $response = Invoke-WebRequest -Uri ($base + $Endpoint) -TimeoutSec 40
        $body = $response.Content
        # Validate before recording a successful response. No images or model calls.
        $null = $body | ConvertFrom-Json
        [IO.File]::WriteAllText($path, $body, [Text.UTF8Encoding]::new($false))
        Start-Sleep -Milliseconds 250
    }
    $value = $body | ConvertFrom-Json
    $requests.Add([pscustomobject]@{url=$base + $Endpoint; file=$Name + '.json'; count=@($value.meals).Where({$null -ne $_}).Count})
    return $value
}

$areas = Get-CatalogResponse 'list.php?a=list' 'areas'
$categories = Get-CatalogResponse 'list.php?c=list' 'categories'
foreach ($letter in [char[]]'abcdefghijklmnopqrstuvwxyz') {
    $response = Get-CatalogResponse ('search.php?f=' + $letter) ('letter-' + $letter)
    foreach ($meal in $response.meals) { if ($null -ne $meal) { $records[$meal.idMeal] = $meal } }
    Write-Output ('Letter {0}: {1} recipes collected' -f $letter, $records.Count)
}

# Cross-check category indices to include names starting with digits or non-Latin characters.
$index = @{}
foreach ($category in $categories.meals) {
    $name = $category.strCategory
    $response = Get-CatalogResponse ('filter.php?c=' + [Uri]::EscapeDataString($name)) ('category-' + $name)
    foreach ($meal in $response.meals) { if ($null -ne $meal) { $index[$meal.idMeal] = $meal } }
    Write-Output ('Category {0}: {1} indexed IDs' -f $name, $index.Count)
}
foreach ($id in @($index.Keys | Sort-Object)) {
    if ($records.ContainsKey($id)) { continue }
    $response = Get-CatalogResponse ('lookup.php?i=' + $id) ('detail-' + $id)
    $meal = @($response.meals | Where-Object { $_.idMeal -eq $id })
    if ($meal.Count -ne 1) { throw ('Missing or mismatched detail: ' + $id) }
    $records[$id] = $meal[0]
}

$result = [ordered]@{
    retrievedAt = [DateTimeOffset]::UtcNow.ToString('o')
    source = $base
    recipeCount = $records.Count
    categoryIndexCount = $index.Count
    indexedIdsMissingDetail = @($index.Keys | Where-Object { -not $records.ContainsKey($_) })
    atLeast100Results = @($requests | Where-Object { $_.count -ge 100 })
    requests = $requests
    meals = @($records.Values | Sort-Object idMeal)
}
$json = $result | ConvertTo-Json -Depth 12
[IO.File]::WriteAllText((Join-Path $root 'catalog.json'), $json, [Text.UTF8Encoding]::new($false))
Write-Output ('Saved {0} recipes; {1} category IDs; {2} requests.' -f $records.Count, $index.Count, $requests.Count)
