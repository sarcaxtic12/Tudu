import { GoogleGenAI, ThinkingLevel, Type } from '@google/genai';
import type { SpendRepo } from '../storage/spendRepo.js';
import { tokenSortRatio } from './stringSimilarity.js';

/**
 * 3-Tier Canadian Transaction Categorization Cascade + Strict PII Scrubber.
 * Matches SPEC.md §4.3. Zero Express imports.
 */

export const CORE_CATEGORIES = [
  'GROCERIES',
  'DINING',
  'COFFEE',
  'TRANSPORT',
  'SHOPPING',
  'ENTERTAINMENT',
  'HEALTH',
  'UTILITIES',
  'SUBSCRIPTIONS',
  'TRAVEL',
  'PERSONAL',
  'NON_SPEND',
  'UNCATEGORIZED',
] as const;

export type CoreCategory = (typeof CORE_CATEGORIES)[number];

const DISPLAY_LABEL_TO_CORE_CATEGORY: Readonly<Record<string, CoreCategory>> = {
  groceries: 'GROCERIES',
  dining: 'DINING',
  'dining & coffee': 'DINING',
  'dining and coffee': 'DINING',
  coffee: 'COFFEE',
  transport: 'TRANSPORT',
  'transit & auto': 'TRANSPORT',
  'transit and auto': 'TRANSPORT',
  transit: 'TRANSPORT',
  shopping: 'SHOPPING',
  entertainment: 'ENTERTAINMENT',
  health: 'HEALTH',
  'health & pharmacy': 'HEALTH',
  'health and pharmacy': 'HEALTH',
  utilities: 'UTILITIES',
  'utilities & bills': 'UTILITIES',
  'utilities and bills': 'UTILITIES',
  subscriptions: 'SUBSCRIPTIONS',
  travel: 'TRAVEL',
  personal: 'PERSONAL',
  'personal care': 'PERSONAL',
  non_spend: 'NON_SPEND',
  'non-spend': 'NON_SPEND',
  other: 'UNCATEGORIZED',
  uncategorized: 'UNCATEGORIZED',
};

export function resolveCoreCategory(raw: string | null | undefined): CoreCategory {
  if (!raw) return 'UNCATEGORIZED';
  const trimmed = raw.trim();
  const upper = trimmed.toUpperCase();
  if (CORE_CATEGORIES.includes(upper as CoreCategory)) {
    return upper as CoreCategory;
  }
  return DISPLAY_LABEL_TO_CORE_CATEGORY[trimmed.toLowerCase()] ?? 'UNCATEGORIZED';
}

export interface CategorizationInput {
  readonly normalizedMerchant: string;
  readonly posPrefixHint: string;
  readonly amountMinor: number;
  readonly instrumentId?: string | null | undefined;
  readonly nowUtc?: number | undefined;
}

export interface CategorizationResult {
  readonly tier: 'TIER_1' | 'TIER_1_5' | 'TIER_2' | 'TIER_3' | 'FALLBACK';
  readonly canonicalMerchantName: string;
  readonly coreCategory: CoreCategory;
  readonly ruleCategory?: string | null | undefined;
  readonly subcategory: string | null;
  readonly confidence: number;
  readonly isAmbiguous: boolean;
  readonly wroteToCache: boolean;
}

export interface GeminiCategorizeRequest {
  readonly scrubbedMerchant: string;
  readonly posPrefixHint: string;
  readonly amountBand: string;
  readonly groundedRetry: boolean;
}

export interface GeminiCategorizeResponse {
  readonly canonicalMerchantName: string;
  readonly coreCategory: CoreCategory;
  readonly subcategory: string | null;
  readonly confidence: number;
  readonly isAmbiguous: boolean;
}

export interface GeminiCategorizerClient {
  categorize(req: GeminiCategorizeRequest): Promise<GeminiCategorizeResponse>;
}

const CACHE_TTL_MS = 180 * 24 * 3_600_000; // 180 days

const CANADIAN_DICTIONARY: Record<string, { category: CoreCategory; subcategory: string }> = {
  'tim hortons': { category: 'COFFEE', subcategory: 'cafe' },
  starbucks: { category: 'COFFEE', subcategory: 'cafe' },
  'second cup': { category: 'COFFEE', subcategory: 'cafe' },
  'bridgehead': { category: 'COFFEE', subcategory: 'cafe' },
  loblaws: { category: 'GROCERIES', subcategory: 'supermarket' },
  'no frills': { category: 'GROCERIES', subcategory: 'discount_grocery' },
  'real canadian superstore': { category: 'GROCERIES', subcategory: 'supermarket' },
  sobeys: { category: 'GROCERIES', subcategory: 'supermarket' },
  metro: { category: 'GROCERIES', subcategory: 'supermarket' },
  'farm boy': { category: 'GROCERIES', subcategory: 'supermarket' },
  freshco: { category: 'GROCERIES', subcategory: 'discount_grocery' },
  'food basics': { category: 'GROCERIES', subcategory: 'discount_grocery' },
  'costco wholesale': { category: 'GROCERIES', subcategory: 'warehouse' },
  'costco gas': { category: 'TRANSPORT', subcategory: 'fuel' },
  'petro canada': { category: 'TRANSPORT', subcategory: 'fuel' },
  shell: { category: 'TRANSPORT', subcategory: 'fuel' },
  esso: { category: 'TRANSPORT', subcategory: 'fuel' },
  'oc transpo': { category: 'TRANSPORT', subcategory: 'transit' },
  presto: { category: 'TRANSPORT', subcategory: 'transit' },
  'uber trip': { category: 'TRANSPORT', subcategory: 'rideshare' },
  'uber eats': { category: 'DINING', subcategory: 'delivery' },
  doordash: { category: 'DINING', subcategory: 'delivery' },
  skipthedishes: { category: 'DINING', subcategory: 'delivery' },
  instacart: { category: 'GROCERIES', subcategory: 'delivery' },
  'shoppers drug mart': { category: 'HEALTH', subcategory: 'pharmacy' },
  rexall: { category: 'HEALTH', subcategory: 'pharmacy' },
  amazon: { category: 'SHOPPING', subcategory: 'online_retail' },
  'canadian tire': { category: 'SHOPPING', subcategory: 'hardware_auto' },
  lcbo: { category: 'DINING', subcategory: 'alcohol' },
  saq: { category: 'DINING', subcategory: 'alcohol' },
  'bell canada': { category: 'UTILITIES', subcategory: 'telecom' },
  rogers: { category: 'UTILITIES', subcategory: 'telecom' },
  telus: { category: 'UTILITIES', subcategory: 'telecom' },
  hydro: { category: 'UTILITIES', subcategory: 'electricity' },
  netflix: { category: 'SUBSCRIPTIONS', subcategory: 'streaming' },
  spotify: { category: 'SUBSCRIPTIONS', subcategory: 'streaming' },
  'air canada': { category: 'TRAVEL', subcategory: 'airline' },
  westjet: { category: 'TRAVEL', subcategory: 'airline' },
  cineplex: { category: 'ENTERTAINMENT', subcategory: 'cinema' },
};

const BILINGUAL_VENUE_REGEXES: Array<{
  re: RegExp;
  category: CoreCategory;
  subcategory: string;
  confidence: number;
}> = [
  {
    re: /\b(cafe|coffee|espresso|roaster|boulangerie|patisserie|bakery|donut|beigne)\b/i,
    category: 'COFFEE',
    subcategory: 'cafe',
    confidence: 0.9,
  },
  {
    re: /\b(restaurant|bistro|grill|pizza|sushi|burger|shawarma|ramen|taco|pub|brasserie|trattoria|pho|diner|cantine)\b/i,
    category: 'DINING',
    subcategory: 'restaurant',
    confidence: 0.88,
  },
  {
    re: /\b(epicerie|grocery|supermarket|marche|market|butcher|boucherie|produce)\b/i,
    category: 'GROCERIES',
    subcategory: 'grocery',
    confidence: 0.88,
  },
  {
    re: /\b(pharmacie|pharmacy|drugstore|clinic|clinique|dental|dentiste|optometrist|physio)\b/i,
    category: 'HEALTH',
    subcategory: 'health',
    confidence: 0.9,
  },
  {
    re: /\b(gas|fuel|essence|stationnement|parking|transit|taxi|cab|autoroute|toll)\b/i,
    category: 'TRANSPORT',
    subcategory: 'transport',
    confidence: 0.88,
  },
  {
    re: /\b(hotel|motel|auberge|airbnb|airline|airport|aeroport)\b/i,
    category: 'TRAVEL',
    subcategory: 'travel',
    confidence: 0.9,
  },
  {
    re: /\b(cinema|theatre|theater|concert|museum|musee|bowling|arcade)\b/i,
    category: 'ENTERTAINMENT',
    subcategory: 'entertainment',
    confidence: 0.86,
  },
  {
    re: /\b(barber|salon|coiffure|spa|gym|fitness)\b/i,
    category: 'PERSONAL',
    subcategory: 'personal_care',
    confidence: 0.86,
  },
];

/**
 * Computes a coarse non-PII amount band (e.g. "<$10", "$10-$50", "$50-$150", ">$150").
 */
export function computeAmountBucket(amountMinor: number): string {
  const abs = Math.abs(Math.trunc(amountMinor));
  if (abs < 1000) return 'UNDER_10';
  if (abs < 5000) return '10_TO_50';
  if (abs < 15000) return '50_TO_150';
  return 'OVER_150';
}

/**
 * Strictly scrubs PII (card numbers/last4, emails, phone numbers, Canadian postal codes,
 * account numbers, and dynamic order IDs) before any text is sent to Tier 3 Gemini.
 */
export function scrubPii(raw: string): string {
  return raw
    .replace(/[A-Z0-9._%+-]+@[A-Z0-9.-]+\.[A-Z]{2,}/gi, '[EMAIL]')
    .replace(/\b[ABCEGHJ-NPRSTVXY]\d[ABCEGHJ-NPRSTV-Z][ -]?\d[ABCEGHJ-NPRSTV-Z]\d\b/gi, '[POSTAL]')
    .replace(/\b(?:\+?1[-.\s]?)?\(?\d{3}\)?[-.\s]?\d{3}[-.\s]?\d{4}\b/g, '[PHONE]')
    .replace(/\b(?:\d[ -]*?){13,19}\b/g, '[PAN]')
    .replace(/(?:ending in|se terminant par|••••|\*{2,4}|acct|account|#)\s*\d{4,12}\b/gi, '[ACCT]')
    .replace(/\b\d{6,}\b/g, '[NUM]')
    .replace(/\s+/g, ' ')
    .trim();
}

/**
 * Production Paid-Tier Gemini 3.5 Flash-Lite client using @google/genai.
 * Uses thinkingConfig.thinkingLevel ('minimal' or 'low' on grounded retry) and
 * strict JSON responseSchema with zero deprecated sampling parameters.
 */
export class GoogleGenAICategorizerClient implements GeminiCategorizerClient {
  private readonly ai: GoogleGenAI;

  constructor(apiKey: string) {
    this.ai = new GoogleGenAI({ apiKey });
  }

  public async categorize(req: GeminiCategorizeRequest): Promise<GeminiCategorizeResponse> {
    const prompt = [
      'Classify this Canadian merchant into one Tudu core category.',
      `Merchant: "${req.scrubbedMerchant}"`,
      req.posPrefixHint ? `POS prefix hint: "${req.posPrefixHint}"` : '',
      `Amount band: ${req.amountBand}`,
      `Allowed coreCategory values: ${CORE_CATEGORIES.join(', ')}.`,
      'Set isAmbiguous=true for multi-category big-box stores (e.g., Walmart, Costco, Amazon) or unclear merchants.',
    ]
      .filter(Boolean)
      .join('\n');

    const response = await this.ai.models.generateContent({
      model: 'gemini-3.5-flash-lite',
      contents: prompt,
      config: {
        thinkingConfig: {
          thinkingLevel: req.groundedRetry ? ThinkingLevel.LOW : ThinkingLevel.MINIMAL,
        },
        ...(req.groundedRetry ? { tools: [{ googleSearch: {} }] } : {}),
        responseMimeType: 'application/json',
        responseSchema: {
          type: Type.OBJECT,
          properties: {
            canonicalMerchantName: { type: Type.STRING },
            coreCategory: {
              type: Type.STRING,
              enum: [...CORE_CATEGORIES],
            },
            subcategory: { type: Type.STRING, nullable: true },
            confidence: { type: Type.NUMBER },
            isAmbiguous: { type: Type.BOOLEAN },
          },
          required: ['canonicalMerchantName', 'coreCategory', 'confidence', 'isAmbiguous'],
        },
      },
    });

    const text = response.text ?? '{}';
    const parsed = JSON.parse(text) as Partial<GeminiCategorizeResponse>;
    const cat = CORE_CATEGORIES.includes(parsed.coreCategory as CoreCategory)
      ? (parsed.coreCategory as CoreCategory)
      : 'UNCATEGORIZED';

    return {
      canonicalMerchantName:
        typeof parsed.canonicalMerchantName === 'string' && parsed.canonicalMerchantName.trim()
          ? parsed.canonicalMerchantName.trim()
          : req.scrubbedMerchant,
      coreCategory: cat,
      subcategory: typeof parsed.subcategory === 'string' ? parsed.subcategory : null,
      confidence:
        typeof parsed.confidence === 'number' && Number.isFinite(parsed.confidence)
          ? Math.min(1, Math.max(0, parsed.confidence))
          : 0,
      isAmbiguous: Boolean(parsed.isAmbiguous),
    };
  }
}

export async function categorizeMerchant(
  input: CategorizationInput,
  spendRepo: SpendRepo,
  geminiClient?: GeminiCategorizerClient,
): Promise<CategorizationResult> {
  const nowUtc = input.nowUtc ?? Date.now();
  const normalized = input.normalizedMerchant.trim().toLowerCase();
  const amountBucket = computeAmountBucket(input.amountMinor);

  if (normalized.length === 0) {
    return {
      tier: 'FALLBACK',
      canonicalMerchantName: 'Unknown Merchant',
      coreCategory: 'UNCATEGORIZED',
      subcategory: null,
      confidence: 0,
      isAmbiguous: true,
      wroteToCache: false,
    };
  }

  // Tier 1: user_merchant_rules exact override (confidence 1.00)
  const userRule = spendRepo.findUserMerchantRule(normalized, input.instrumentId, amountBucket);
  if (userRule) {
    const trimmedRuleCat = userRule.core_category.trim();
    const cat = resolveCoreCategory(trimmedRuleCat);
    return {
      tier: 'TIER_1',
      canonicalMerchantName: normalized,
      coreCategory: cat,
      ruleCategory: trimmedRuleCat || cat,
      subcategory: userRule.subcategory,
      confidence: 1.0,
      isAmbiguous: false,
      wroteToCache: false,
    };
  }

  // Tier 1.5: llm_merchant_cache (180-day TTL)
  const cached = spendRepo.getLlmCache(normalized, input.posPrefixHint, nowUtc);
  if (cached) {
    const cat = CORE_CATEGORIES.includes(cached.core_category as CoreCategory)
      ? (cached.core_category as CoreCategory)
      : 'UNCATEGORIZED';
    return {
      tier: 'TIER_1_5',
      canonicalMerchantName: cached.canonical_merchant_name,
      coreCategory: cat,
      subcategory: cached.subcategory,
      confidence: cached.confidence,
      isAmbiguous: false,
      wroteToCache: false,
    };
  }

  // Tier 2a: Exact Canadian merchant dictionary (0.95)
  const dictMatch = CANADIAN_DICTIONARY[normalized];
  if (dictMatch) {
    return {
      tier: 'TIER_2',
      canonicalMerchantName: normalized,
      coreCategory: dictMatch.category,
      subcategory: dictMatch.subcategory,
      confidence: 0.95,
      isAmbiguous: false,
      wroteToCache: false,
    };
  }

  // Tier 2b: Bilingual venue regexes (0.85 - 0.92)
  for (const rule of BILINGUAL_VENUE_REGEXES) {
    if (rule.re.test(normalized)) {
      return {
        tier: 'TIER_2',
        canonicalMerchantName: normalized,
        coreCategory: rule.category,
        subcategory: rule.subcategory,
        confidence: rule.confidence,
        isAmbiguous: false,
        wroteToCache: false,
      };
    }
  }

  // Tier 2c: Fuzzy token_sort_ratio >= 92.0 against Canadian dictionary (0.85)
  let bestFuzzyKey: string | null = null;
  let bestFuzzyScore = 0;
  for (const key of Object.keys(CANADIAN_DICTIONARY)) {
    const ratio = tokenSortRatio(normalized, key);
    if (ratio >= 92.0 && ratio > bestFuzzyScore) {
      bestFuzzyScore = ratio;
      bestFuzzyKey = key;
    }
  }
  if (bestFuzzyKey) {
    const entry = CANADIAN_DICTIONARY[bestFuzzyKey];
    if (entry) {
      return {
        tier: 'TIER_2',
        canonicalMerchantName: bestFuzzyKey,
        coreCategory: entry.category,
        subcategory: entry.subcategory,
        confidence: 0.85,
        isAmbiguous: false,
        wroteToCache: false,
      };
    }
  }

  // Tier 3: Injectable Gemini 3.5 Flash-Lite with strict PII scrubbing
  if (geminiClient) {
    const scrubbedMerchant = scrubPii(normalized);
    let llmResult = await geminiClient.categorize({
      scrubbedMerchant,
      posPrefixHint: input.posPrefixHint,
      amountBand: amountBucket,
      groundedRetry: false,
    });

    if (llmResult.confidence < 0.65) {
      llmResult = await geminiClient.categorize({
        scrubbedMerchant,
        posPrefixHint: input.posPrefixHint,
        amountBand: amountBucket,
        groundedRetry: true,
      });
    }

    if (llmResult.confidence < 0.65) {
      return {
        tier: 'FALLBACK',
        canonicalMerchantName: llmResult.canonicalMerchantName || scrubbedMerchant,
        coreCategory: 'UNCATEGORIZED',
        subcategory: null,
        confidence: llmResult.confidence,
        isAmbiguous: true,
        wroteToCache: false,
      };
    }

    // Write back to Tier 1.5 cache ONLY at confidence >= 0.85 and non-ambiguous
    let wroteToCache = false;
    if (llmResult.confidence >= 0.85 && !llmResult.isAmbiguous) {
      spendRepo.upsertLlmCache({
        normalized_merchant: normalized,
        pos_prefix_hint: input.posPrefixHint,
        canonical_merchant_name: llmResult.canonicalMerchantName,
        core_category: llmResult.coreCategory,
        subcategory: llmResult.subcategory,
        confidence: llmResult.confidence,
        expires_at_utc: nowUtc + CACHE_TTL_MS,
      });
      wroteToCache = true;
    }

    return {
      tier: 'TIER_3',
      canonicalMerchantName: llmResult.canonicalMerchantName,
      coreCategory: llmResult.coreCategory,
      subcategory: llmResult.subcategory,
      confidence: llmResult.confidence,
      isAmbiguous: llmResult.isAmbiguous,
      wroteToCache,
    };
  }

  return {
    tier: 'FALLBACK',
    canonicalMerchantName: normalized,
    coreCategory: 'UNCATEGORIZED',
    subcategory: null,
    confidence: 0,
    isAmbiguous: true,
    wroteToCache: false,
  };
}
