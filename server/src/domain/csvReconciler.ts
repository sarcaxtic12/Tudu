import { normalizeCanadianMerchant } from './merchantNormalizer.js';
import { parseMoneyToMinor } from './nonPurchaseFilter.js';

/**
 * Zero-dependency CIBC CSV statement parser & reconciler.
 * Supports 4-column (date,merchant,debit,credit) and 5-column (+card_last4) CIBC exports.
 * Pure domain module: zero Express imports, integer cents only.
 */

export interface ParsedCibcCsvRow {
  readonly lineNumber: number;
  readonly logicalDate: string; // YYYY-MM-DD
  readonly rawMerchant: string;
  readonly normalizedMerchant: string;
  readonly posPrefixHint: string;
  readonly amountMinor: number; // positive integer cents
  readonly entryType: 'PURCHASE' | 'REFUND_CREDIT';
  readonly cardLast4: string | null;
}

export interface ExistingLedgerTx {
  readonly id: string;
  readonly logicalDate: string;
  readonly amountMinor: number;
  readonly normalizedMerchant: string;
  readonly status: string;
}

export interface CsvReconcileMatch {
  readonly csvRow: ParsedCibcCsvRow;
  readonly matchedTransactionId: string;
}

export interface CsvReconcileResult {
  readonly matched: CsvReconcileMatch[];
  readonly unmatchedPurchases: ParsedCibcCsvRow[];
  readonly refunds: ParsedCibcCsvRow[];
  readonly skippedRows: number;
}

function parseCsvLine(line: string): string[] {
  const fields: string[] = [];
  let current = '';
  let inQuotes = false;

  for (let i = 0; i < line.length; i += 1) {
    const ch = line[i];
    if (inQuotes) {
      if (ch === '"') {
        if (line[i + 1] === '"') {
          current += '"';
          i += 1;
        } else {
          inQuotes = false;
        }
      } else {
        current += ch;
      }
    } else if (ch === '"') {
      inQuotes = true;
    } else if (ch === ',') {
      fields.push(current.trim());
      current = '';
    } else {
      current += ch;
    }
  }
  fields.push(current.trim());
  return fields;
}

function parseIsoDateFlexible(raw: string): string | null {
  const trimmed = raw.trim();
  if (/^\d{4}-\d{2}-\d{2}$/.test(trimmed)) return trimmed;
  const slashMatch = /^(\d{2})\/(\d{2})\/(\d{4})$/.exec(trimmed);
  if (slashMatch) {
    return `${slashMatch[3]}-${slashMatch[1]}-${slashMatch[2]}`;
  }
  return null;
}

export function parseCibcCsv(csvText: string): { rows: ParsedCibcCsvRow[]; skippedRows: number } {
  const lines = csvText
    .replace(/\r\n/g, '\n')
    .replace(/\r/g, '\n')
    .split('\n')
    .map((l) => l.trim())
    .filter((l) => l.length > 0);

  const rows: ParsedCibcCsvRow[] = [];
  let skippedRows = 0;

  for (let i = 0; i < lines.length; i += 1) {
    const line = lines[i] ?? '';
    const cols = parseCsvLine(line);
    if (cols.length < 4) {
      skippedRows += 1;
      continue;
    }

    const logicalDate = parseIsoDateFlexible(cols[0] ?? '');
    if (!logicalDate) {
      // Header row or malformed date
      skippedRows += 1;
      continue;
    }

    const rawMerchant = cols[1] ?? '';
    const debitStr = cols[2] ?? '';
    const creditStr = cols[3] ?? '';
    const cardCol = cols[4] ?? '';

    const debitMinor = debitStr ? parseMoneyToMinor(debitStr) : null;
    const creditMinor = creditStr ? parseMoneyToMinor(creditStr) : null;

    let amountMinor: number | null = null;
    let entryType: 'PURCHASE' | 'REFUND_CREDIT' = 'PURCHASE';

    if (debitMinor !== null && debitMinor > 0) {
      amountMinor = debitMinor;
      entryType = 'PURCHASE';
    } else if (creditMinor !== null && creditMinor > 0) {
      amountMinor = creditMinor;
      entryType = 'REFUND_CREDIT';
    } else {
      skippedRows += 1;
      continue;
    }

    const norm = normalizeCanadianMerchant(rawMerchant);
    const last4Match = /(\d{4})$/.exec(cardCol.replace(/\D/g, ''));

    rows.push({
      lineNumber: i + 1,
      logicalDate,
      rawMerchant,
      normalizedMerchant: norm.normalized,
      posPrefixHint: norm.posPrefixHint,
      amountMinor,
      entryType,
      cardLast4: last4Match?.[1] ?? null,
    });
  }

  return { rows, skippedRows };
}

function daysBetweenIso(a: string, b: string): number {
  const ta = Date.parse(`${a}T00:00:00Z`);
  const tb = Date.parse(`${b}T00:00:00Z`);
  return Math.abs(Math.round((ta - tb) / 86_400_000));
}

export function reconcileCibcCsv(
  csvText: string,
  existingLedger: readonly ExistingLedgerTx[],
): CsvReconcileResult {
  const { rows, skippedRows } = parseCibcCsv(csvText);
  const usedTxIds = new Set<string>();
  const matched: CsvReconcileMatch[] = [];
  const unmatchedPurchases: ParsedCibcCsvRow[] = [];
  const refunds: ParsedCibcCsvRow[] = [];

  for (const row of rows) {
    if (row.entryType === 'REFUND_CREDIT') {
      refunds.push(row);
      continue;
    }

    const candidate = existingLedger.find(
      (tx) =>
        !usedTxIds.has(tx.id) &&
        tx.amountMinor === row.amountMinor &&
        daysBetweenIso(tx.logicalDate, row.logicalDate) <= 3 &&
        (tx.normalizedMerchant === row.normalizedMerchant ||
          tx.normalizedMerchant === '' ||
          row.normalizedMerchant === ''),
    );

    if (candidate) {
      usedTxIds.add(candidate.id);
      matched.push({ csvRow: row, matchedTransactionId: candidate.id });
    } else {
      unmatchedPurchases.push(row);
    }
  }

  return { matched, unmatchedPurchases, refunds, skippedRows };
}
