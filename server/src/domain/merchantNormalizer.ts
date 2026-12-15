import {
  boundedTokenSetRatio,
  jaroWinkler,
  tokenSortRatio,
  trigramJaccard,
} from './stringSimilarity.js';

/**
 * 12-Step Canadian Merchant Normalizer & Discriminator-Guarded Similarity Engine.
 * Matches SPEC.md §4.3 exactly. Zero Express imports.
 */

export interface NormalizedMerchantResult {
  readonly normalized: string;
  readonly posPrefixHint: string;
}

export interface MerchantSimilarityResult {
  readonly score: number; // 0..1
  readonly blockedByDiscriminator: boolean;
}

// 22 protected discriminator tokens from SPEC.md §4.3
export const PROTECTED_DISCRIMINATORS = new Set<string>([
  'gas',
  'fuel',
  'wholesale',
  'pharmacy',
  'eats',
  'trip',
  'rides',
  'prime',
  'express',
  'grocery',
  'market',
  'mobile',
  'wireless',
  'internet',
  'home',
  'liquor',
  'optical',
  'tire',
  'auto',
  'parking',
  'transit',
  'hotel',
]);

const CANADIAN_PROVINCES = new Set<string>([
  'on',
  'qc',
  'bc',
  'ab',
  'mb',
  'sk',
  'ns',
  'nb',
  'nl',
  'pe',
  'nt',
  'nu',
  'yt',
  'ca',
  'can',
  'canada',
]);

const CANADIAN_CITIES = new Set<string>([
  'toronto',
  'ottawa',
  'montreal',
  'vancouver',
  'calgary',
  'edmonton',
  'winnipeg',
  'quebec',
  'hamilton',
  'kitchener',
  'waterloo',
  'london',
  'halifax',
  'victoria',
  'mississauga',
  'brampton',
  'markham',
  'vaughan',
  'scarborough',
  'etobicoke',
  'north york',
  'gatineau',
  'laval',
  'longueuil',
  'burnaby',
  'surrey',
  'richmond',
  'saskatoon',
  'regina',
  'kelowna',
  'barrie',
  'kingston',
  'guelph',
  'oakville',
  'burlington',
  'oshawa',
  'windsor',
  'kanata',
  'nepean',
  'orleans',
]);

const LEGAL_SUFFIXES = new Set<string>([
  'inc',
  'ltd',
  'ltee',
  'enr',
  'corp',
  'co',
  'llc',
  'ulc',
  'lp',
  'llp',
  'limited',
  'incorporated',
  'company',
]);

const CANADIAN_BRAND_ALIASES: Record<string, string> = {
  'amzn mktp': 'amazon',
  'amzn': 'amazon',
  'amazon ca': 'amazon',
  'amazon com': 'amazon',
  'sdm': 'shoppers drug mart',
  'shoppers drug': 'shoppers drug mart',
  'pharmaprix': 'shoppers drug mart',
  'tim hortons': 'tim hortons',
  'tims': 'tim hortons',
  'loblaws': 'loblaws',
  'nofrills': 'no frills',
  'no frills': 'no frills',
  'rcss': 'real canadian superstore',
  'superstore': 'real canadian superstore',
  'sobeys': 'sobeys',
  'metro': 'metro',
  'farm boy': 'farm boy',
  'freshco': 'freshco',
  'food basics': 'food basics',
  'lcbo': 'lcbo',
  'saq': 'saq',
  'presto': 'presto',
  'oc transpo': 'oc transpo',
  'uber eats': 'uber eats',
  'ubereats': 'uber eats',
  'uber trip': 'uber trip',
  'doordash': 'doordash',
  'dd doordash': 'doordash',
  'skip the dishes': 'skipthedishes',
  'skipthedishes': 'skipthedishes',
  'instacart': 'instacart',
  'ic instacart': 'instacart',
  'canadian tire': 'canadian tire',
  'cdn tire': 'canadian tire',
  'petro canada': 'petro canada',
  'petrocan': 'petro canada',
};

const PRESERVED_PREFIXES: Array<{ re: RegExp; hint: string; replacement: string }> = [
  { re: /^DD\s*\*\s*/i, hint: 'DD *', replacement: 'DOORDASH ' },
  { re: /^UBER\s*\*\s*/i, hint: 'UBER *', replacement: 'UBER ' },
  { re: /^IC\s*\*\s*/i, hint: 'IC*', replacement: 'INSTACART ' },
];

const STRIPPABLE_PREFIXES: Array<{ re: RegExp; hint: string }> = [
  { re: /^SQ\s*\*\s*/i, hint: 'SQ *' },
  { re: /^TST\s*\*\s*/i, hint: 'TST*' },
  { re: /^SP\s*\*\s*/i, hint: 'SP *' },
  { re: /^PAYPAL\s*\*\s*/i, hint: 'PAYPAL *' },
  { re: /^POS\s+/i, hint: 'POS' },
  { re: /^LS\s+/i, hint: 'LS' },
  { re: /^CKE\s*\*\s*/i, hint: 'CKE*' },
  { re: /^WPY\s*\*\s*/i, hint: 'WPY*' },
  { re: /^FSP\s*\*\s*/i, hint: 'FSP*' },
];

export function normalizeCanadianMerchant(raw: string): NormalizedMerchantResult {
  // Step 1: Unicode NFKD ASCII folding (French diacritics)
  let s = raw
    .normalize('NFKD')
    .replace(/[\u0300-\u036f]/g, '')
    .trim();

  if (s.length === 0) {
    return { normalized: '', posPrefixHint: '' };
  }

  // Step 2: OC Transpo SRID canonicalization
  if (/^OCT\*[A-Z0-9]{10,16}$/i.test(s)) {
    return { normalized: 'oc transpo', posPrefixHint: 'OCT*' };
  }

  // Step 3: Payment-facilitator / POS prefix stripping (preserving DD *, UBER *, IC*)
  let posPrefixHint = '';
  let matchedPreserved = false;
  for (const p of PRESERVED_PREFIXES) {
    if (p.re.test(s)) {
      posPrefixHint = p.hint;
      s = s.replace(p.re, p.replacement);
      matchedPreserved = true;
      break;
    }
  }
  if (!matchedPreserved) {
    for (const p of STRIPPABLE_PREFIXES) {
      if (p.re.test(s)) {
        posPrefixHint = p.hint;
        s = s.replace(p.re, '');
        break;
      }
    }
  }

  // Step 4: Dynamic order-hash removal
  s = s.replace(/\*(?=[A-Z0-9]*\d)[A-Z0-9]{5,14}\b/gi, ' ');

  // Step 5: Embedded 10-digit phone number removal
  s = s.replace(/\b(?:\+?1[-.\s]?)?\(?\d{3}\)?[-.\s]?\d{3}[-.\s]?\d{4}\b/g, ' ');

  // Step 6: Glued store-number separation
  s = s.replace(/#\s*\d{1,6}\b/g, ' ');

  // Step 7: Contactless QPS tag stripping
  s = s.replace(/\bQPS\b/gi, ' ');

  // Step 8 & 9 & 10: Lowercase, & -> and, strip www./TLDs/punctuation
  s = s
    .toLowerCase()
    .replace(/&/g, ' and ')
    .replace(/\bwww\./g, '')
    .replace(/\.(com|ca|net|org|co|io)\b/g, '')
    .replace(/[^a-z0-9\s]/g, ' ')
    .replace(/\s+/g, ' ')
    .trim();

  // Step 8 (iterative Canadian city/province suffix stripping), Step 9 (standalone store/terminal numbers),
  // and Step 11 (iterative legal suffix stripping with non-empty guard)
  let tokens = s.split(' ').filter(Boolean);
  let changed = true;
  while (changed && tokens.length > 1) {
    changed = false;
    const last = tokens[tokens.length - 1] ?? '';
    const lastTwo = tokens.length >= 2 ? `${tokens[tokens.length - 2]} ${last}` : '';

    if (LEGAL_SUFFIXES.has(last)) {
      tokens.pop();
      changed = true;
      continue;
    }
    if (CANADIAN_PROVINCES.has(last)) {
      tokens.pop();
      changed = true;
      continue;
    }
    if (lastTwo && CANADIAN_CITIES.has(lastTwo) && tokens.length > 2) {
      tokens.pop();
      tokens.pop();
      changed = true;
      continue;
    }
    if (CANADIAN_CITIES.has(last)) {
      tokens.pop();
      changed = true;
      continue;
    }
    // Step 9: standalone store/terminal numbers (e.g. "0412", "1234")
    if (/^\d{2,6}$/.test(last)) {
      tokens.pop();
      changed = true;
      continue;
    }
  }

  let normalized = tokens.join(' ').trim();

  // Step 12: Canonical Canadian brand alias lookup
  const exactAlias = CANADIAN_BRAND_ALIASES[normalized];
  if (exactAlias) {
    normalized = exactAlias;
  } else {
    for (const [alias, canonical] of Object.entries(CANADIAN_BRAND_ALIASES)) {
      if (normalized.startsWith(`${alias} `) && !hasProtectedDiscriminator(normalized.slice(alias.length + 1))) {
        normalized = canonical;
        break;
      }
    }
  }

  return { normalized, posPrefixHint };
}

function extractDiscriminators(normalized: string): Set<string> {
  const found = new Set<string>();
  for (const token of normalized.split(/\s+/)) {
    if (PROTECTED_DISCRIMINATORS.has(token)) {
      found.add(token);
    }
  }
  return found;
}

function hasProtectedDiscriminator(text: string): boolean {
  return extractDiscriminators(text).size > 0;
}

/**
 * Discriminator-guarded similarity score on 0..1 scale.
 * Disagreement on any protected discriminator forces S_merch = 0.15 and blocks auto-merge.
 */
export function computeMerchantSimilarity(aRaw: string, bRaw: string): MerchantSimilarityResult {
  const a = aRaw.trim().toLowerCase();
  const b = bRaw.trim().toLowerCase();

  if (a.length === 0 || b.length === 0) {
    return { score: 0, blockedByDiscriminator: false };
  }
  if (a === b) {
    return { score: 1, blockedByDiscriminator: false };
  }

  const discA = extractDiscriminators(a);
  const discB = extractDiscriminators(b);

  if (discA.size > 0 || discB.size > 0) {
    let same = discA.size === discB.size;
    if (same) {
      for (const d of discA) {
        if (!discB.has(d)) {
          same = false;
          break;
        }
      }
    }
    if (!same) {
      return { score: 0.15, blockedByDiscriminator: true };
    }
  }

  const tsr = tokenSortRatio(a, b) / 100;
  const btsr = boundedTokenSetRatio(a, b) / 100;
  const jw = jaroWinkler(a, b);
  const tri = trigramJaccard(a, b);

  const score = Math.min(1, Math.max(0, 0.35 * tsr + 0.25 * btsr + 0.2 * jw + 0.2 * tri));
  return { score, blockedByDiscriminator: false };
}
