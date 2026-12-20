import { computeMerchantSimilarity } from './merchantNormalizer.js';
import { getLocalClockParts } from './temporal.js';

/**
 * 1-to-1 Bipartite CIBC-over-Wallet Deduplication Engine.
 * Matches SPEC.md §4.3. Pure domain module: zero Express imports.
 */

export interface DedupCandidate {
  readonly id: string;
  readonly source: 'CIBC' | 'WALLET';
  readonly amountMinor: number; // integer cents
  readonly currencyCode: string;
  readonly normalizedMerchant: string;
  readonly cardLast4: string | null;
  readonly occurredAtUtc: number;
  readonly tzIana: string;
  readonly status: string; // PENDING_INBOX | PROVISIONAL_HOLD | TRANSIT_TAP_HOLD | APPROVED | ...
  readonly isDebit?: boolean | undefined;
  readonly fxRateToCad?: number | undefined; // optional daily CAD rate (e.g. 1.38 for USD->CAD)
}

export type DedupAction =
  | 'NEW'
  | 'SAME_SOURCE_DUP'
  | 'AUTO_MERGE'
  | 'REVIEW_PAIR'
  | 'SUPERSEDE_HOLD';

export interface DedupDecision {
  readonly action: DedupAction;
  readonly matchedCandidateId: string | null;
  readonly score: number;
  readonly reason: string;
  readonly winningAmountMinor: number;
}

const SAME_SOURCE_WINDOW_MS = 90_000; // 90s
const MIN_DELTA_MS = -3 * 60_000; // -3m skew
const MAX_STANDARD_DELTA_MS = 72 * 3_600_000; // 72h
const MAX_LATE_BANK_DELTA_MS = 120 * 3_600_000; // 120h
const MISSING_MERCHANT_MAX_DELTA_MS = 10 * 60_000; // 10m

function isOvernightReplay(cibcUtc: number, walletUtc: number, tzIana: string): boolean {
  const deltaMs = cibcUtc - walletUtc;
  if (deltaMs < 0 || deltaMs > 8 * 3_600_000) return false;
  const cLocal = getLocalClockParts(cibcUtc, tzIana);
  const wLocal = getLocalClockParts(walletUtc, tzIana);
  const cMins = cLocal.hour * 60 + cLocal.minute;
  const wMins = wLocal.hour * 60 + wLocal.minute;
  // CIBC arrives 00:00–01:30 for a Wallet tap from 18:00–23:30 previous evening
  return cMins <= 90 && wMins >= 18 * 60 && wMins <= 23 * 60 + 30;
}

function computeTimeScore(deltaMs: number, overnightReplay: boolean): number {
  if (overnightReplay) return 0.92;
  if (deltaMs < MIN_DELTA_MS || deltaMs > MAX_LATE_BANK_DELTA_MS) return 0;
  if (deltaMs <= 10 * 60_000) return 1.0;
  if (deltaMs <= 2 * 3_600_000) return 0.95;
  if (deltaMs <= 24 * 3_600_000) return 0.85;
  if (deltaMs <= MAX_STANDARD_DELTA_MS) return 0.72;
  return 0.55; // 72–120h late-bank review pass
}

function computeCardScore(a: string | null, b: string | null): number {
  if (a && b) return a === b ? 1.0 : 0.0;
  return 0.5;
}

function isFxMatch(
  cibc: DedupCandidate,
  wallet: DedupCandidate,
): { matched: boolean; reason: string } {
  if (cibc.currencyCode === wallet.currencyCode) {
    return { matched: false, reason: '' };
  }
  const fxRate = cibc.fxRateToCad ?? wallet.fxRateToCad ?? 1.38;
  // CIBC 2.5% CC / 3.5% Advantage Debit spread + ±5.5% tolerance
  const spread = cibc.isDebit || wallet.isDebit ? 1.035 : 1.025;
  const expectedCadMinor = Math.round(wallet.amountMinor * fxRate * spread);
  if (expectedCadMinor <= 0) return { matched: false, reason: '' };
  const diffRatio = Math.abs(cibc.amountMinor - expectedCadMinor) / expectedCadMinor;
  if (diffRatio <= 0.055) {
    return { matched: true, reason: `FX match within 5.5% (spread=${spread})` };
  }
  return { matched: false, reason: '' };
}

export interface DedupOptions {
  readonly autoDetectCardHolds?: boolean | undefined;
}

/**
 * Evaluates an incoming notification candidate against existing unmatched candidates
 * using FIFO ordering for identical same-day purchases (e.g., two $4.50 coffees).
 */
export function evaluateDedup(
  incoming: DedupCandidate,
  existingCandidates: readonly DedupCandidate[],
  options?: DedupOptions,
): DedupDecision {
  const autoDetectCardHolds = options?.autoDetectCardHolds ?? true;
  // 1. Same-source idempotency window (<= 90s, same amount, same merchant/card)
  for (const cand of existingCandidates) {
    if (cand.source !== incoming.source) continue;
    const absDelta = Math.abs(incoming.occurredAtUtc - cand.occurredAtUtc);
    if (absDelta <= SAME_SOURCE_WINDOW_MS && cand.amountMinor === incoming.amountMinor) {
      const sim = computeMerchantSimilarity(incoming.normalizedMerchant, cand.normalizedMerchant);
      if (
        !sim.blockedByDiscriminator &&
        (sim.score >= 0.85 ||
          (incoming.normalizedMerchant === '' && cand.normalizedMerchant === ''))
      ) {
        return {
          action: 'SAME_SOURCE_DUP',
          matchedCandidateId: cand.id,
          score: 1.0,
          reason: 'Same-source idempotency within 90s',
          winningAmountMinor: cand.amountMinor,
        };
      }
    }
  }

  // 2. Cross-source matching (WALLET <-> CIBC only), sorted FIFO by occurredAtUtc ASC
  const crossSource = existingCandidates
    .filter((c) => c.source !== incoming.source)
    .sort((a, b) => a.occurredAtUtc - b.occurredAtUtc || a.id.localeCompare(b.id));

  let bestDecision: DedupDecision | null = null;

  for (const cand of crossSource) {
    const cibc = incoming.source === 'CIBC' ? incoming : cand;
    const wallet = incoming.source === 'WALLET' ? incoming : cand;

    const deltaMs = cibc.occurredAtUtc - wallet.occurredAtUtc;
    const overnight = isOvernightReplay(cibc.occurredAtUtc, wallet.occurredAtUtc, incoming.tzIana);
    const timeScore = computeTimeScore(deltaMs, overnight);
    if (timeScore === 0) continue;

    const cardScore = computeCardScore(cibc.cardLast4, wallet.cardLast4);
    if (cibc.cardLast4 && wallet.cardLast4 && cibc.cardLast4 !== wallet.cardLast4) {
      continue;
    }

    const merchSim = computeMerchantSimilarity(cibc.normalizedMerchant, wallet.normalizedMerchant);
    if (merchSim.blockedByDiscriminator) {
      continue;
    }

    // Specialized state machine A: Gas pump provisional hold ($50-$250) superseded within 72h
    if (
      autoDetectCardHolds &&
      wallet.status === 'PROVISIONAL_HOLD' &&
      cibc.status !== 'PROVISIONAL_HOLD' &&
      deltaMs >= MIN_DELTA_MS &&
      deltaMs <= MAX_STANDARD_DELTA_MS &&
      merchSim.score >= 0.7 &&
      cibc.amountMinor <= wallet.amountMinor
    ) {
      return {
        action: 'SUPERSEDE_HOLD',
        matchedCandidateId: cand.id,
        score: 0.95,
        reason: 'Final CIBC charge supersedes gas pump PROVISIONAL_HOLD',
        winningAmountMinor: cibc.amountMinor,
      };
    }

    // Specialized state machine B: Transit $0/$1 tap hold superseded by settled fare
    if (
      autoDetectCardHolds &&
      wallet.status === 'TRANSIT_TAP_HOLD' &&
      cibc.status !== 'TRANSIT_TAP_HOLD' &&
      deltaMs >= MIN_DELTA_MS &&
      deltaMs <= MAX_LATE_BANK_DELTA_MS &&
      merchSim.score >= 0.7
    ) {
      return {
        action: 'SUPERSEDE_HOLD',
        matchedCandidateId: cand.id,
        score: 0.95,
        reason: 'Settled CIBC transit fare supersedes TRANSIT_TAP_HOLD',
        winningAmountMinor: cibc.amountMinor,
      };
    }

    const exactAmt =
      cibc.currencyCode === wallet.currencyCode && cibc.amountMinor === wallet.amountMinor;

    // Missing-merchant auto-merge: ONLY when EXACT_AMT, S_card == 1.0, -3m <= Δt <= 10m
    if (
      exactAmt &&
      (cibc.normalizedMerchant === '' || wallet.normalizedMerchant === '') &&
      cardScore === 1.0 &&
      deltaMs >= MIN_DELTA_MS &&
      deltaMs <= MISSING_MERCHANT_MAX_DELTA_MS
    ) {
      return {
        action: 'AUTO_MERGE',
        matchedCandidateId: cand.id,
        score: 0.9,
        reason: 'Missing-merchant exact-amount card+time auto-merge',
        winningAmountMinor: cibc.amountMinor,
      };
    }

    // Standard exact-amount bipartite score
    if (exactAmt) {
      const sStandard = 0.55 * merchSim.score + 0.25 * timeScore + 0.2 * cardScore;
      const isLatePass = deltaMs > MAX_STANDARD_DELTA_MS;

      if (!isLatePass && sStandard >= 0.85) {
        // FIFO: return first qualifying auto-merge match immediately
        return {
          action: 'AUTO_MERGE',
          matchedCandidateId: cand.id,
          score: sStandard,
          reason: overnight
            ? 'Overnight replay CIBC-over-Wallet auto-merge'
            : 'Exact-amount CIBC-over-Wallet auto-merge',
          winningAmountMinor: cibc.amountMinor,
        };
      }

      if (sStandard >= 0.62) {
        if (!bestDecision || sStandard > bestDecision.score) {
          bestDecision = {
            action: 'REVIEW_PAIR',
            matchedCandidateId: cand.id,
            score: sStandard,
            reason: isLatePass
              ? 'Late-bank 72-120h review match'
              : 'Ambiguous CIBC/Wallet match (0.62-0.85)',
            winningAmountMinor: cibc.amountMinor,
          };
        }
      }
      continue;
    }

    // Specialized state machine C: Post-tap tips (1.00 < A_C / A_W <= 1.35)
    if (
      cibc.currencyCode === wallet.currencyCode &&
      wallet.amountMinor > 0 &&
      cibc.amountMinor > wallet.amountMinor &&
      cibc.amountMinor * 100 <= wallet.amountMinor * 135 &&
      merchSim.score >= 0.75 &&
      deltaMs >= MIN_DELTA_MS &&
      deltaMs <= MAX_STANDARD_DELTA_MS
    ) {
      const tipScore = 0.8 * merchSim.score + 0.2 * timeScore;
      if (!bestDecision || tipScore > bestDecision.score) {
        bestDecision = {
          action: tipScore >= 0.85 ? 'AUTO_MERGE' : 'REVIEW_PAIR',
          matchedCandidateId: cand.id,
          score: tipScore,
          reason: 'Post-tap tip match (1.00 < A_C/A_W <= 1.35)',
          winningAmountMinor: cibc.amountMinor,
        };
      }
      continue;
    }

    // Specialized state machine D: Foreign currency (±5.5% around daily CAD rate + CIBC 2.5%/3.5% spread)
    const fx = isFxMatch(cibc, wallet);
    if (fx.matched && merchSim.score >= 0.7 && deltaMs >= MIN_DELTA_MS && deltaMs <= MAX_LATE_BANK_DELTA_MS) {
      const fxScore = 0.75 * merchSim.score + 0.25 * timeScore;
      if (!bestDecision || fxScore > bestDecision.score) {
        bestDecision = {
          action: fxScore >= 0.85 ? 'AUTO_MERGE' : 'REVIEW_PAIR',
          matchedCandidateId: cand.id,
          score: fxScore,
          reason: fx.reason,
          winningAmountMinor: cibc.amountMinor,
        };
      }
    }
  }

  return (
    bestDecision ?? {
      action: 'NEW',
      matchedCandidateId: null,
      score: 0,
      reason: 'No matching cross-source candidate',
      winningAmountMinor: incoming.amountMinor,
    }
  );
}
