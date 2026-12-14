/**
 * Zero-dependency string similarity metrics for Canadian merchant matching.
 */

function levenshteinDistance(a: string, b: string): number {
  if (a === b) return 0;
  const m = a.length;
  const n = b.length;
  if (m === 0) return n;
  if (n === 0) return m;

  let prev = new Array<number>(n + 1);
  let curr = new Array<number>(n + 1);
  for (let j = 0; j <= n; j += 1) {
    prev[j] = j;
  }

  for (let i = 1; i <= m; i += 1) {
    curr[0] = i;
    const ca = a.charCodeAt(i - 1);
    for (let j = 1; j <= n; j += 1) {
      const cost = ca === b.charCodeAt(j - 1) ? 0 : 1;
      const del = (prev[j] ?? 0) + 1;
      const ins = (curr[j - 1] ?? 0) + 1;
      const sub = (prev[j - 1] ?? 0) + cost;
      curr[j] = Math.min(del, ins, sub);
    }
    const tmp = prev;
    prev = curr;
    curr = tmp;
  }
  return prev[n] ?? 0;
}

function normalizedLevenshteinRatio(a: string, b: string): number {
  if (a.length === 0 && b.length === 0) return 100;
  const maxLen = Math.max(a.length, b.length);
  if (maxLen === 0) return 100;
  const dist = levenshteinDistance(a, b);
  return ((maxLen - dist) / maxLen) * 100;
}

function tokenize(input: string): string[] {
  return input
    .toLowerCase()
    .trim()
    .split(/\s+/)
    .filter((t) => t.length > 0);
}

/**
 * RapidFuzz-style token_sort_ratio on a 0..100 scale.
 */
export function tokenSortRatio(a: string, b: string): number {
  const sa = tokenize(a).sort().join(' ');
  const sb = tokenize(b).sort().join(' ');
  return normalizedLevenshteinRatio(sa, sb);
}

/**
 * Bounded token_set_ratio on a 0..100 scale.
 * Unlike unbounded token_set_ratio, penalizes partial subset matches so a single
 * common token ("coffee") cannot falsely score 100 against a longer merchant name.
 */
export function boundedTokenSetRatio(a: string, b: string): number {
  const ta = new Set(tokenize(a));
  const tb = new Set(tokenize(b));
  if (ta.size === 0 && tb.size === 0) return 100;
  if (ta.size === 0 || tb.size === 0) return 0;

  const intersection: string[] = [];
  const diffA: string[] = [];
  const diffB: string[] = [];

  for (const token of ta) {
    if (tb.has(token)) {
      intersection.push(token);
    } else {
      diffA.push(token);
    }
  }
  for (const token of tb) {
    if (!ta.has(token)) {
      diffB.push(token);
    }
  }

  intersection.sort();
  diffA.sort();
  diffB.sort();

  const interStr = intersection.join(' ');
  const combinedA = [interStr, diffA.join(' ')].filter(Boolean).join(' ');
  const combinedB = [interStr, diffB.join(' ')].filter(Boolean).join(' ');

  const baseMax = Math.max(
    normalizedLevenshteinRatio(interStr, combinedA),
    normalizedLevenshteinRatio(interStr, combinedB),
    normalizedLevenshteinRatio(combinedA, combinedB),
  );

  // Coverage bound: cap by token overlap ratio so tiny subsets don't hit 100%
  const unionSize = ta.size + tb.size - intersection.length;
  const jaccard = unionSize === 0 ? 1 : intersection.length / unionSize;
  const coverageFactor = 0.55 + 0.45 * jaccard;
  return Math.min(100, baseMax * coverageFactor);
}

/**
 * Jaro-Winkler similarity on a 0..1 scale.
 */
export function jaroWinkler(a: string, b: string): number {
  const s1 = a.toLowerCase().trim();
  const s2 = b.toLowerCase().trim();
  if (s1 === s2) return 1;
  if (s1.length === 0 || s2.length === 0) return 0;

  const matchDistance = Math.max(0, Math.floor(Math.max(s1.length, s2.length) / 2) - 1);
  const s1Matches = new Array<boolean>(s1.length).fill(false);
  const s2Matches = new Array<boolean>(s2.length).fill(false);

  let matches = 0;
  for (let i = 0; i < s1.length; i += 1) {
    const start = Math.max(0, i - matchDistance);
    const end = Math.min(i + matchDistance + 1, s2.length);
    for (let j = start; j < end; j += 1) {
      if (s2Matches[j]) continue;
      if (s1[i] !== s2[j]) continue;
      s1Matches[i] = true;
      s2Matches[j] = true;
      matches += 1;
      break;
    }
  }

  if (matches === 0) return 0;

  let transpositions = 0;
  let k = 0;
  for (let i = 0; i < s1.length; i += 1) {
    if (!s1Matches[i]) continue;
    while (!s2Matches[k]) k += 1;
    if (s1[i] !== s2[k]) transpositions += 1;
    k += 1;
  }

  const jaro =
    (matches / s1.length + matches / s2.length + (matches - transpositions / 2) / matches) / 3;

  let prefix = 0;
  const maxPrefix = Math.min(4, s1.length, s2.length);
  for (let i = 0; i < maxPrefix; i += 1) {
    if (s1[i] === s2[i]) prefix += 1;
    else break;
  }

  return jaro + prefix * 0.1 * (1 - jaro);
}

/**
 * Character trigram Jaccard similarity on a 0..1 scale.
 */
export function trigramJaccard(a: string, b: string): number {
  const s1 = a.toLowerCase().trim();
  const s2 = b.toLowerCase().trim();
  if (s1 === s2) return 1;
  if (s1.length === 0 || s2.length === 0) return 0;

  const trigrams = (s: string): Set<string> => {
    const padded = `  ${s} `;
    const set = new Set<string>();
    for (let i = 0; i <= padded.length - 3; i += 1) {
      set.add(padded.slice(i, i + 3));
    }
    return set;
  };

  const t1 = trigrams(s1);
  const t2 = trigrams(s2);
  let inter = 0;
  for (const g of t1) {
    if (t2.has(g)) inter += 1;
  }
  const union = t1.size + t2.size - inter;
  return union === 0 ? 0 : inter / union;
}
