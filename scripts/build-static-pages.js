#!/usr/bin/env node
/**
 * Splits backend/service/src/main/resources/apod_data.json into small static
 * JSON shards so GitHub Pages can lazy-load 6 APOD objects at a time with zero backend.
 *
 * Output (default: frontend/src/assets/data):
 *   - meta.json         summary metadata (total, pageSize, totalPages, latestDate, oldestDate)
 *   - pages/<n>.json    6 APOD objects per file, newest first (0.json = newest 6)
 *   - years/<YYYY>.json APOD objects grouped by year for fast detail-view lookup
 *   - search-index.json slim searchable index (date, title, explanation snippet, url, media_type)
 */

const fs = require('fs/promises');
const path = require('path');

const REPO_ROOT = path.join(__dirname, '..');
const INPUT_FILE = process.env.APOD_DATA_FILE
  || path.join(REPO_ROOT, 'backend', 'service', 'src', 'main', 'resources', 'apod_data.json');
const OUTPUT_DIR = process.env.STATIC_DATA_OUT
  || path.join(REPO_ROOT, 'frontend', 'src', 'assets', 'data');
const PAGE_SIZE = Math.max(1, Number.parseInt(process.env.APOD_PAGE_SIZE || '6', 10));
const SNIPPET_LIMIT = 240;

async function main() {
  const raw = await fs.readFile(INPUT_FILE, 'utf8');
  const records = JSON.parse(raw);

  if (!Array.isArray(records)) {
    throw new Error(`Expected JSON array in ${INPUT_FILE}`);
  }

  // Deduplicate by date, skip records without a real http(s) media URL, and sort newest first.
  const byDate = new Map();
  let skippedInvalid = 0;
  for (const record of records) {
    if (!record || typeof record.date !== 'string' || record.date.trim() === '') {
      skippedInvalid++;
      continue;
    }
    const url = typeof record.url === 'string' ? record.url.trim() : '';
    if (!/^https?:\/\//i.test(url)) {
      skippedInvalid++;
      continue;
    }
    byDate.set(record.date.trim(), record);
  }
  const sorted = Array.from(byDate.values()).sort((a, b) => b.date.localeCompare(a.date));

  const pagesDir = path.join(OUTPUT_DIR, 'pages');
  const yearsDir = path.join(OUTPUT_DIR, 'years');

  await fs.rm(OUTPUT_DIR, { recursive: true, force: true });
  await fs.mkdir(pagesDir, { recursive: true });
  await fs.mkdir(yearsDir, { recursive: true });

  // 1. Write 6-item page chunks.
  const totalPages = Math.ceil(sorted.length / PAGE_SIZE);
  for (let page = 0; page < totalPages; page++) {
    const slice = sorted.slice(page * PAGE_SIZE, (page + 1) * PAGE_SIZE);
    await fs.writeFile(
      path.join(pagesDir, `${page}.json`),
      JSON.stringify(slice),
      'utf8'
    );
  }

  // 2. Write per-year lookup shards.
  const byYear = new Map();
  for (const record of sorted) {
    const year = record.date.slice(0, 4);
    if (!byYear.has(year)) {
      byYear.set(year, []);
    }
    byYear.get(year).push(record);
  }
  for (const [year, entries] of byYear.entries()) {
    await fs.writeFile(
      path.join(yearsDir, `${year}.json`),
      JSON.stringify(entries),
      'utf8'
    );
  }

  // 3. Write compact client-side search index.
  const searchIndex = sorted.map((record) => {
    const explanation = typeof record.explanation === 'string' ? record.explanation : '';
    return {
      date: record.date,
      title: record.title || '',
      explanation: explanation.length > SNIPPET_LIMIT
        ? `${explanation.slice(0, SNIPPET_LIMIT)}...`
        : explanation,
      url: record.url || '',
      hdurl: record.hdurl || '',
      media_type: record.media_type || 'image',
      credit: record.credit || '',
    };
  });
  await fs.writeFile(
    path.join(OUTPUT_DIR, 'search-index.json'),
    JSON.stringify(searchIndex),
    'utf8'
  );

  // 4. Write metadata summary.
  const meta = {
    total: sorted.length,
    pageSize: PAGE_SIZE,
    totalPages,
    latestDate: sorted.length > 0 ? sorted[0].date : null,
    oldestDate: sorted.length > 0 ? sorted[sorted.length - 1].date : null,
    generatedAt: new Date().toISOString(),
  };
  await fs.writeFile(
    path.join(OUTPUT_DIR, 'meta.json'),
    JSON.stringify(meta, null, 2) + '\n',
    'utf8'
  );

  console.log(
    `Generated ${totalPages} page chunks (${PAGE_SIZE}/page), ${byYear.size} year shards, `
    + `and search index for ${sorted.length} APOD records (skipped ${skippedInvalid} without valid URL) in ${OUTPUT_DIR}`
  );
}

main().catch((err) => {
  console.error('Failed to build static APOD pages:', err);
  process.exit(1);
});
