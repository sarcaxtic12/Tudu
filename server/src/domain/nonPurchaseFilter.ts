/**
 * Bilingual EN/FR Non-Purchase Filter (Gates 0-8) and CIBC/Google Wallet payload parser.
 * Pure domain module: zero Express imports, integer cents only.
 */

export type FilterDecision =
  | 'PURCHASE'
  | 'REFUND_CREDIT'
  | 'PREAUTH_RELEASE'
  | 'TRANSIT_TAP_HOLD'
  | 'PROVISIONAL_HOLD'
  | 'DROPPED_REDACTED'
  | 'DROPPED_OTP'
  | 'DROPPED_SECURITY'
  | 'DROPPED_FRAUD_PROMPT'
  | 'DROPPED_DECLINED'
  | 'DROPPED_REMINDER'
  | 'DROPPED_TRANSFER'
  | 'DROPPED_CARD_VERIFY';

export type NotificationSource = 'CIBC' | 'WALLET';

export interface RawNotificationInput {
  readonly packageName: string;
  readonly channelId?: string | null | undefined;
  readonly title?: string | null | undefined;
  readonly body?: string | null | undefined;
  readonly postedAtUtc: number;
  readonly tzIana?: string | undefined;
}

export interface ParsedNotification {
  readonly source: NotificationSource;
  readonly decision: FilterDecision;
  readonly shouldDrop: boolean;
  readonly amountMinor: number | null;
  readonly currencyCode: string;
  readonly rawMerchant: string | null;
  readonly cardLast4: string | null;
  readonly isDebit: boolean;
  readonly isGasHold: boolean;
  readonly isTransitTap: boolean;
  readonly reason: string;
}

const REDACTED_PATTERNS = [
  /sensitive notification content hidden/i,
  /contenu de notification sensible masqu[eé]/i,
  /contents? hidden/i,
  /contenu masqu[eé]/i,
];

const OTP_PATTERNS = [
  /\b(otp|otvc|one[- ]time (passcode|code|password)|verification code|security code)\b/i,
  /\b(code de v[eé]rification|code [aà] usage unique|code de s[eé]curit[eé])\b/i,
  /\bdo not share this code\b/i,
  /\bne partagez pas ce code\b/i,
];

const SECURITY_PATTERNS = [
  /\b(new sign[- ]?in|signed in|password changed|biometric|two[- ]factor|2fa|device registered)\b/i,
  /\b(nouvelle connexion|mot de passe modifi[eé]|alerte de s[eé]curit[eé])\b/i,
];

const FRAUD_PROMPT_PATTERNS = [
  /\b(did you (make|authorize) this|reply yes or no|unusual activity|suspicious transaction)\b/i,
  /\b(avez[- ]vous effectu[eé] cet achat|activit[eé] inhabituelle|r[eé]pondez oui ou non)\b/i,
];

const DECLINED_PATTERNS = [
  /\b(declined|insufficient funds|nsf|unable to process|transaction failed|card blocked)\b/i,
  /\b(refus[eé]e?|fonds insuffisants|transaction [eé]chou[eé]e|carte bloqu[eé]e)\b/i,
];

const REMINDER_PATTERNS = [
  /\b(statement (is )?ready|payment due|minimum payment|bill reminder|e-statement|relev[eé] disponible|paiement d[uû])\b/i,
];

const TRANSFER_PATTERNS = [
  /\b(interac e-?transfer|e-?transfer|virement interac|account transfer|transfert de compte|deposited into your account|auto-deposit|d[eé]p[oô]t automatique)\b/i,
];

const GAS_PREAUTH_RELEASE_PATTERNS = [
  /\b(pre-?auth(orization)? release|hold released|lib[eé]ration de pr[eé]autorisation)\b/i,
];

const REFUND_PATTERNS = [
  /\b(refund|credit posted|credited to|return processed|remboursement|cr[eé]dit port[eé]|cr[eé]dit[eé])\b/i,
];

const TRANSIT_PATTERNS = [
  /\b(presto|oc transpo|oct\*[a-z0-9]{8,16}|stm\b|ttc\b|translink|go transit|up express|exo\b|rtl\b|sto\b)\b/i,
];

const GAS_MERCHANT_PATTERNS = [
  /\b(shell|esso|petro[- ]?canada|ultramar|pioneer|husky|chevron|mobil|circle k|couche[- ]?tard|costco gas|canadian tire gas|irving)\b/i,
];

/**
 * Parses a decimal currency string (e.g. "1,234.56" or "12,50") strictly into integer cents
 * without floating-point arithmetic.
 */
export function parseMoneyToMinor(raw: string): number | null {
  const cleaned = raw.trim().replace(/\s+/g, '');
  // Handle French decimal comma like "12,50" when no dot is present
  let normalized = cleaned;
  if (/^\d[\d\s]*,\d{2}$/.test(cleaned)) {
    normalized = cleaned.replace(',', '.');
  } else {
    normalized = cleaned.replace(/,/g, '');
  }
  const match = /^(\d+)(?:\.(\d{1,2}))?$/.exec(normalized);
  if (!match) return null;
  const whole = Number.parseInt(match[1] ?? '0', 10);
  const fracRaw = match[2] ?? '';
  const frac =
    fracRaw.length === 0
      ? 0
      : fracRaw.length === 1
        ? Number.parseInt(fracRaw, 10) * 10
        : Number.parseInt(fracRaw, 10);
  return whole * 100 + frac;
}

function detectSource(packageName: string): NotificationSource {
  if (packageName.toLowerCase().includes('cibc')) {
    return 'CIBC';
  }
  return 'WALLET';
}

function extractAmountAndCurrency(text: string): { amountMinor: number | null; currencyCode: string } {
  // Match patterns like "$14.50", "CA$14.50", "CAD 14.50", "US$10.00", "USD 10.00", "14,50 $"
  const prefixMatch =
    /(?:\b(CAD|USD|EUR|GBP|MXN|JPY)\b|(CA\$|US\$|\$))\s*([0-9][0-9,]*(?:[.,][0-9]{2})?)/i.exec(
      text,
    );
  if (prefixMatch) {
    const sym = (prefixMatch[1] ?? prefixMatch[2] ?? '$').toUpperCase();
    const numStr = prefixMatch[3] ?? '';
    const minor = parseMoneyToMinor(numStr);
    let currencyCode = 'CAD';
    if (sym === 'USD' || sym === 'US$') currencyCode = 'USD';
    else if (sym === 'EUR') currencyCode = 'EUR';
    else if (sym === 'GBP') currencyCode = 'GBP';
    else if (sym === 'MXN') currencyCode = 'MXN';
    else if (sym === 'JPY') currencyCode = 'JPY';
    return { amountMinor: minor, currencyCode };
  }

  const suffixMatch = /([0-9][0-9\s]*[.,][0-9]{2})\s*(\$|CAD|USD|EUR|GBP)/i.exec(text);
  if (suffixMatch) {
    const minor = parseMoneyToMinor(suffixMatch[1] ?? '');
    const sym = (suffixMatch[2] ?? '$').toUpperCase();
    const currencyCode = sym === '$' ? 'CAD' : sym;
    return { amountMinor: minor, currencyCode };
  }

  return { amountMinor: null, currencyCode: 'CAD' };
}

function extractCardLast4(text: string): string | null {
  const match = /(?:ending in|se terminant par|••••|\*{2,4}|card\s*#?)\s*(\d{4})\b/i.exec(text);
  return match?.[1] ?? null;
}

function extractRawMerchant(title: string, body: string, source: NotificationSource): string | null {
  // CIBC style: "A purchase of $12.34 was made at TIM HORTONS #1234 on your CIBC card ending in 4321"
  // or French: "Un achat de 12,34 $ a été effectué chez TIM HORTONS sur votre carte..."
  const atMatch =
    /\b(?:at|chez|from|de)\s+([A-Za-z0-9À-ÿ*#'&./\-\s]{2,64}?)(?:\s+(?:on your|with your|using|sur votre|avec votre|for\s|\$|CAD|USD|\.|,|$))/i.exec(
      body,
    );
  if (atMatch?.[1]) {
    return atMatch[1].trim();
  }

  // Google Wallet style: title is often the merchant name ("Tim Hortons"), body is "$4.50 • Visa •••• 4321"
  if (source === 'WALLET' && title.trim().length > 0 && !/google wallet|payment|tap/i.test(title)) {
    return title.trim();
  }

  return null;
}

export function filterAndParseNotification(input: RawNotificationInput): ParsedNotification {
  const title = (input.title ?? '').trim();
  const body = (input.body ?? '').trim();
  const combined = `${title} ${body}`.trim();
  const source = detectSource(input.packageName);

  // Gate 0: OS-redacted or empty
  if (combined.length === 0 || REDACTED_PATTERNS.some((re) => re.test(combined))) {
    return {
      source,
      decision: 'DROPPED_REDACTED',
      shouldDrop: true,
      amountMinor: null,
      currencyCode: 'CAD',
      rawMerchant: null,
      cardLast4: null,
      isDebit: false,
      isGasHold: false,
      isTransitTap: false,
      reason: 'Gate 0: OS-redacted or empty notification',
    };
  }

  // Gate 1: OTP / OTVC
  if (OTP_PATTERNS.some((re) => re.test(combined))) {
    return {
      source,
      decision: 'DROPPED_OTP',
      shouldDrop: true,
      amountMinor: null,
      currencyCode: 'CAD',
      rawMerchant: null,
      cardLast4: null,
      isDebit: false,
      isGasHold: false,
      isTransitTap: false,
      reason: 'Gate 1: OTP/OTVC verification code',
    };
  }

  // Gate 2: Security / login alert
  if (SECURITY_PATTERNS.some((re) => re.test(combined))) {
    return {
      source,
      decision: 'DROPPED_SECURITY',
      shouldDrop: true,
      amountMinor: null,
      currencyCode: 'CAD',
      rawMerchant: null,
      cardLast4: null,
      isDebit: false,
      isGasHold: false,
      isTransitTap: false,
      reason: 'Gate 2: Login or security alert',
    };
  }

  // Gate 3: Fraud prompt
  if (FRAUD_PROMPT_PATTERNS.some((re) => re.test(combined))) {
    return {
      source,
      decision: 'DROPPED_FRAUD_PROMPT',
      shouldDrop: true,
      amountMinor: null,
      currencyCode: 'CAD',
      rawMerchant: null,
      cardLast4: null,
      isDebit: false,
      isGasHold: false,
      isTransitTap: false,
      reason: 'Gate 3: Fraud confirmation prompt',
    };
  }

  // Gate 4: Declined / NSF
  if (DECLINED_PATTERNS.some((re) => re.test(combined))) {
    return {
      source,
      decision: 'DROPPED_DECLINED',
      shouldDrop: true,
      amountMinor: null,
      currencyCode: 'CAD',
      rawMerchant: null,
      cardLast4: null,
      isDebit: false,
      isGasHold: false,
      isTransitTap: false,
      reason: 'Gate 4: Declined or NSF transaction',
    };
  }

  // Gate 5: Bill reminders / statement ready
  if (REMINDER_PATTERNS.some((re) => re.test(combined))) {
    return {
      source,
      decision: 'DROPPED_REMINDER',
      shouldDrop: true,
      amountMinor: null,
      currencyCode: 'CAD',
      rawMerchant: null,
      cardLast4: null,
      isDebit: false,
      isGasHold: false,
      isTransitTap: false,
      reason: 'Gate 5: Bill or statement reminder',
    };
  }

  // Gate 6: Interac e-Transfer / account transfer
  if (TRANSFER_PATTERNS.some((re) => re.test(combined))) {
    return {
      source,
      decision: 'DROPPED_TRANSFER',
      shouldDrop: true,
      amountMinor: null,
      currencyCode: 'CAD',
      rawMerchant: null,
      cardLast4: null,
      isDebit: false,
      isGasHold: false,
      isTransitTap: false,
      reason: 'Gate 6: Interac e-Transfer or account transfer',
    };
  }

  const { amountMinor, currencyCode } = extractAmountAndCurrency(combined);
  const cardLast4 = extractCardLast4(combined);
  const rawMerchant = extractRawMerchant(title, body, source);
  const isDebit = /\b(debit|advantage debit|interac|chequing|ch[eè]ques)\b/i.test(combined);
  const isTransitTap = TRANSIT_PATTERNS.some((re) => re.test(combined));
  const isGasMerchant = GAS_MERCHANT_PATTERNS.some((re) => re.test(combined));

  // Gate 7: $0.00 / $1.00 card verification hold (except known transit taps)
  if (amountMinor !== null && (amountMinor === 0 || amountMinor === 100)) {
    if (isTransitTap) {
      return {
        source,
        decision: 'TRANSIT_TAP_HOLD',
        shouldDrop: false,
        amountMinor,
        currencyCode,
        rawMerchant,
        cardLast4,
        isDebit,
        isGasHold: false,
        isTransitTap: true,
        reason: 'Transit $0/$1 tap hold',
      };
    }
    return {
      source,
      decision: 'DROPPED_CARD_VERIFY',
      shouldDrop: true,
      amountMinor,
      currencyCode,
      rawMerchant,
      cardLast4,
      isDebit,
      isGasHold: false,
      isTransitTap: false,
      reason: 'Gate 7: $0.00/$1.00 card verification hold',
    };
  }

  // Gate 8a: Gas pump pre-auth release credit
  if (GAS_PREAUTH_RELEASE_PATTERNS.some((re) => re.test(combined))) {
    return {
      source,
      decision: 'PREAUTH_RELEASE',
      shouldDrop: false,
      amountMinor,
      currencyCode,
      rawMerchant,
      cardLast4,
      isDebit,
      isGasHold: true,
      isTransitTap: false,
      reason: 'Gate 8: Gas pump pre-auth release',
    };
  }

  // Gate 8b: Refund / credit isolation
  if (REFUND_PATTERNS.some((re) => re.test(combined))) {
    return {
      source,
      decision: 'REFUND_CREDIT',
      shouldDrop: false,
      amountMinor,
      currencyCode,
      rawMerchant,
      cardLast4,
      isDebit,
      isGasHold: false,
      isTransitTap: false,
      reason: 'Gate 8: Refund/credit isolated from budget burn',
    };
  }

  // Gas pump provisional hold ($50 - $250 exact round dollar hold at a gas station)
  const isGasHold =
    isGasMerchant &&
    amountMinor !== null &&
    amountMinor >= 5000 &&
    amountMinor <= 25000 &&
    amountMinor % 500 === 0 &&
    (source === 'WALLET' || /\b(pre-?auth|hold|pump)\b/i.test(combined));

  return {
    source,
    decision: isGasHold ? 'PROVISIONAL_HOLD' : 'PURCHASE',
    shouldDrop: false,
    amountMinor,
    currencyCode,
    rawMerchant,
    cardLast4,
    isDebit,
    isGasHold,
    isTransitTap,
    reason: isGasHold ? 'Gas pump provisional hold' : 'Valid purchase notification',
  };
}
