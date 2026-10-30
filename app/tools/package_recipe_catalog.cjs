// Package the downloaded, category-cross-checked API snapshot. No inferred cuisines.
const fs = require('node:fs');
const path = require('node:path');
const input = path.resolve(process.argv[2]);
const project = path.resolve(__dirname, '..');
const catalog = JSON.parse(fs.readFileSync(path.join(input, 'catalog.json'), 'utf8'));
const areas = JSON.parse(fs.readFileSync(path.join(input, 'areas.json'), 'utf8')).meals;
const byCountry = new Map(areas.map(row => [row.strCountry, row.strArea]));
const byArea = new Map(areas.map(row => [row.strArea, row.strArea]));
if (catalog.indexedIdsMissingDetail.length || catalog.recipeCount !== catalog.categoryIndexCount)
  throw new Error('The downloaded category index is incomplete.');
const entries = catalog.meals.map(meal => {
  const cuisine = byCountry.get(meal.strCountry) || byCountry.get(meal.strArea) || byArea.get(meal.strArea);
  if (!cuisine) throw new Error(`Unmapped cuisine: ${meal.idMeal}`);
  return { cuisine, meal };
});
const oldOptions = ['Italian', 'Indian', 'Chinese', 'Mediterranean', 'British'];
const cuisines = [...oldOptions, ...[...new Set(entries.map(row => row.cuisine))].filter(x => !oldOptions.includes(x)).sort()];
const output = path.join(project, 'app/src/main/resources/themealdb');
fs.mkdirSync(output, { recursive: true });
fs.writeFileSync(path.join(output, 'catalog.json'), '{\n' +
  `"retrievedAt":${JSON.stringify(catalog.retrievedAt)},\n"entries":[\n` +
  entries.map(row => JSON.stringify(row)).join(',\n') + '\n]}\n');
const optionsFile = path.join(project, 'app/src/main/java/com/group26/aicooking/domain/model/PreferenceOptions.kt');
const source = fs.readFileSync(optionsFile, 'utf8');
fs.writeFileSync(optionsFile, source.replace(/val cuisines = listOf\([\s\S]*?\)/,
  'val cuisines = listOf(\n' + cuisines.map(x => `        ${JSON.stringify(x)}`).join(',\n') + ',\n    )'));
console.log(JSON.stringify({ recipes: entries.length, cuisineOptions: cuisines.length, output }));
