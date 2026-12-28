const fs = require('fs/promises');
const path = require('path');

const NASA_APOD_BASIC_URL = 'https://science.nasa.gov/wp-json/wp/v2/apod-basic';

async function getNewYorkDate() {
  const formatter = new Intl.DateTimeFormat('en-CA', {
    timeZone: 'America/New_York',
    year: 'numeric',
    month: '2-digit',
    day: '2-digit'
  });
  return formatter.format(new Date());
}

function toApodId(isoDate) {
  return isoDate.replace(/-/g, '').slice(2);
}

function normalizeUrl(raw) {
  const trimmed = typeof raw === 'string' ? raw.trim() : '';
  if (!trimmed) return '';
  return trimmed.startsWith('//') ? `https:${trimmed}` : trimmed;
}

function stripHtml(raw) {
  if (typeof raw !== 'string') return '';
  return raw
    .replace(/<[^>]*>/g, '')
    .replace(/&amp;/g, '&')
    .replace(/&lt;/g, '<')
    .replace(/&gt;/g, '>')
    .replace(/&quot;/g, '"')
    .replace(/&#0?39;/g, "'")
    .replace(/\s+/g, ' ')
    .trim();
}

function normalizeNasaRecord(record) {
  const html = typeof record.basic_html === 'string' ? record.basic_html : '';
  const mediaType = (record.media_type || 'image').toLowerCase();
  const hdurl = normalizeUrl(record.hdurl);

  let url = hdurl;
  let resolvedType = mediaType;

  if (mediaType === 'video') {
    const iframeMatch = html.match(/<iframe[^>]+src=["']([^"']+)["']/i);
    const mp4Match = html.match(/<source[^>]+src=["']([^"']+\.mp4[^"']*)["']/i)
      || html.match(/href=["']([^"']+\.mp4[^"']*)["']/i);
    const videoUrl = normalizeUrl((iframeMatch && iframeMatch[1]) || (mp4Match && mp4Match[1]) || '');
    if (videoUrl) {
      url = videoUrl;
    } else if (hdurl) {
      resolvedType = 'image';
      url = hdurl;
    }
  } else {
    const imgMatch = html.match(/<img[^>]+src=["']([^"']+)["']/i);
    url = normalizeUrl((imgMatch && imgMatch[1]) || '') || hdurl;
  }

  return {
    date: record.date,
    title: stripHtml(record.title || ''),
    explanation: stripHtml(record.explanation || '').replace(/^Explanation:\s*/i, ''),
    credit: stripHtml(record.credit || record.copyright || ''),
    copyright: stripHtml(record.copyright || ''),
    media_type: resolvedType,
    service_version: 'v1',
    url,
    ...(hdurl ? { hdurl } : {})
  };
}

async function fetchApodWithRetry(date, retries = 3) {
  const url = `${NASA_APOD_BASIC_URL}/${toApodId(date)}`;
  for (let i = 0; i < retries; i++) {
    try {
      console.log(`Fetching APOD for date: ${date} from ${url} (Attempt ${i + 1}/${retries})`);
      const response = await fetch(url);
      if (!response.ok) {
        throw new Error(`HTTP error! status: ${response.status}`);
      }
      return await response.json();
    } catch (error) {
      console.error(`Error fetching APOD: ${error.message}`);
      if (i === retries - 1) throw error;
      const delay = 2000 * Math.pow(2, i);
      console.log(`Retrying in ${delay}ms...`);
      await new Promise(res => setTimeout(res, delay));
    }
  }
}

async function main() {
  try {
    const inputDate = process.argv[2];
    const targetDate = (inputDate && inputDate.trim() !== '') ? inputDate.trim() : await getNewYorkDate();
    console.log(`Target Date resolved to: ${targetDate}`);

    const dataFilePath = path.join(__dirname, '..', 'service', 'src', 'main', 'resources', 'apod_data.json');
    let existingData = [];

    try {
      const fileContent = await fs.readFile(dataFilePath, 'utf8');
      if (fileContent.trim() !== '') {
        existingData = JSON.parse(fileContent);
      }
      if (!Array.isArray(existingData)) {
        existingData = [];
      }
    } catch (error) {
      if (error.code === 'ENOENT') {
        console.log('apod_data.json does not exist. A new array will be created.');
      } else {
        console.warn('Could not parse existing apod_data.json, starting fresh.', error.message);
      }
    }

    const exists = existingData.some(entry => entry.date === targetDate);
    const githubOutput = process.env.GITHUB_OUTPUT;

    if (exists) {
      console.log(`APOD for ${targetDate} already exists. Skipping.`);
      if (githubOutput) {
        await fs.appendFile(githubOutput, `changed=false\napod_date=${targetDate}\n`);
      }
      process.exit(0);
    }

    const rawRecord = await fetchApodWithRetry(targetDate);
    const apodData = normalizeNasaRecord(rawRecord);

    if (!/^https?:\/\//i.test(apodData.url || '')) {
      console.warn(`Skipping APOD payload without valid media URL for ${targetDate}: "${apodData.url}"`);
      if (githubOutput) {
        await fs.appendFile(githubOutput, `changed=false\napod_date=${targetDate}\n`);
      }
      process.exit(0);
    }

    existingData.push(apodData);
    existingData.sort((a, b) => new Date(a.date) - new Date(b.date));

    await fs.mkdir(path.dirname(dataFilePath), { recursive: true });
    await fs.writeFile(dataFilePath, JSON.stringify(existingData, null, 2) + '\n', 'utf8');
    console.log(`Successfully appended APOD for ${targetDate}.`);

    if (githubOutput) {
      await fs.appendFile(githubOutput, `changed=true\napod_date=${targetDate}\n`);
    }
  } catch (error) {
    console.error('Workflow failed:', error);
    process.exit(1);
  }
}

main();
