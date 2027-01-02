/**
 * Pure BigInt-backed Fixed-Point Decimal engine for deterministic ERP math.
 * Matches java.math.BigDecimal with RoundingMode.HALF_UP across all scales.
 * Zero external dependencies.
 */

export type RoundingMode = 'HALF_UP';

function pow10(n: number): bigint {
  return n <= 0 ? 1n : 10n ** BigInt(n);
}

function absBigInt(v: bigint): bigint {
  return v < 0n ? -v : v;
}

function normalizeDecimalString(raw: string): string {
  const s = raw.trim();
  if (!s) return '0';
  const numCheck = Number(s);
  if (!Number.isFinite(numCheck)) return '0';

  const sciMatch = /^([+-]?)(\d+)(?:\.(\d*))?[eE]([+-]?\d+)$/.exec(s);
  if (sciMatch) {
    const sign = sciMatch[1] === '-' ? '-' : '';
    const intPart = sciMatch[2];
    const fracPart = sciMatch[3] || '';
    const exp = parseInt(sciMatch[4], 10);
    const digits = intPart + fracPart;
    const decimalPos = intPart.length + exp;
    if (decimalPos <= 0) {
      return `${sign}0.${'0'.repeat(-decimalPos)}${digits}`;
    }
    if (decimalPos >= digits.length) {
      return `${sign}${digits}${'0'.repeat(decimalPos - digits.length)}`;
    }
    return `${sign}${digits.slice(0, decimalPos)}.${digits.slice(decimalPos)}`;
  }

  const plainMatch = /^([+-]?)(\d*)(?:\.(\d*))?$/.exec(s);
  if (!plainMatch) {
    return String(numCheck);
  }
  const sign = plainMatch[1] === '-' ? '-' : '';
  const intPart = plainMatch[2] || '0';
  const fracPart = plainMatch[3] || '';
  return fracPart.length > 0 ? `${sign}${intPart}.${fracPart}` : `${sign}${intPart}`;
}

export class FixedDecimal {
  readonly unscaled: bigint;
  readonly scale: number;

  private constructor(unscaled: bigint, scale: number) {
    this.unscaled = unscaled;
    this.scale = scale;
  }

  static readonly ZERO = new FixedDecimal(0n, 0);
  static readonly ONE = new FixedDecimal(1n, 0);
  static readonly HUNDRED = new FixedDecimal(100n, 0);

  static from(value: number | string | FixedDecimal | undefined | null): FixedDecimal {
    if (value instanceof FixedDecimal) return value;
    if (value === undefined || value === null) return FixedDecimal.ZERO;
    if (typeof value === 'number') {
      if (!Number.isFinite(value)) return FixedDecimal.ZERO;
      return FixedDecimal.fromString(value.toString());
    }
    return FixedDecimal.fromString(String(value));
  }

  static fromString(raw: string): FixedDecimal {
    const clean = normalizeDecimalString(raw);
    const neg = clean.startsWith('-');
    const unsigned = neg ? clean.slice(1) : clean;
    const parts = unsigned.split('.');
    const intPart = parts[0] || '0';
    const fracPart = parts[1] || '';
    const scale = fracPart.length;
    const combined = `${intPart}${fracPart}`.replace(/^0+/, '') || '0';
    let unscaled = BigInt(combined);
    if (neg && unscaled !== 0n) unscaled = -unscaled;
    return new FixedDecimal(unscaled, scale);
  }

  isZero(): boolean {
    return this.unscaled === 0n;
  }

  isPositive(): boolean {
    return this.unscaled > 0n;
  }

  isNegative(): boolean {
    return this.unscaled < 0n;
  }

  compareTo(otherInput: number | string | FixedDecimal): number {
    const other = FixedDecimal.from(otherInput);
    const targetScale = Math.max(this.scale, other.scale);
    const a = this.unscaled * pow10(targetScale - this.scale);
    const b = other.unscaled * pow10(targetScale - other.scale);
    return a < b ? -1 : a > b ? 1 : 0;
  }

  add(otherInput: number | string | FixedDecimal): FixedDecimal {
    const other = FixedDecimal.from(otherInput);
    const targetScale = Math.max(this.scale, other.scale);
    const a = this.unscaled * pow10(targetScale - this.scale);
    const b = other.unscaled * pow10(targetScale - other.scale);
    return new FixedDecimal(a + b, targetScale);
  }

  sub(otherInput: number | string | FixedDecimal): FixedDecimal {
    const other = FixedDecimal.from(otherInput);
    const targetScale = Math.max(this.scale, other.scale);
    const a = this.unscaled * pow10(targetScale - this.scale);
    const b = other.unscaled * pow10(targetScale - other.scale);
    return new FixedDecimal(a - b, targetScale);
  }

  mul(otherInput: number | string | FixedDecimal): FixedDecimal {
    const other = FixedDecimal.from(otherInput);
    return new FixedDecimal(this.unscaled * other.unscaled, this.scale + other.scale);
  }

  div(otherInput: number | string | FixedDecimal, targetScale = 12): FixedDecimal {
    const other = FixedDecimal.from(otherInput);
    if (other.unscaled === 0n) return FixedDecimal.ZERO;
    const neg = (this.unscaled < 0n) !== (other.unscaled < 0n);
    const numAbs = absBigInt(this.unscaled);
    const denAbs = absBigInt(other.unscaled);
    const shift = targetScale + other.scale - this.scale;
    const scaledNum = shift >= 0 ? numAbs * pow10(shift) : numAbs;
    const scaledDen = shift < 0 ? denAbs * pow10(-shift) : denAbs;

    const quotient = scaledNum / scaledDen;
    const remainder = scaledNum % scaledDen;
    // HALF_UP: round away from zero when 2 * remainder >= denominator
    const rounded = remainder * 2n >= scaledDen ? quotient + 1n : quotient;
    return new FixedDecimal(neg && rounded !== 0n ? -rounded : rounded, targetScale);
  }

  round(targetScale: number, _mode: RoundingMode = 'HALF_UP'): FixedDecimal {
    if (targetScale < 0) return this;
    if (this.scale === targetScale) return this;
    if (this.scale < targetScale) {
      return new FixedDecimal(this.unscaled * pow10(targetScale - this.scale), targetScale);
    }
    const diff = this.scale - targetScale;
    const divisor = pow10(diff);
    const neg = this.unscaled < 0n;
    const absVal = absBigInt(this.unscaled);
    const quotient = absVal / divisor;
    const remainder = absVal % divisor;
    const rounded = remainder * 2n >= divisor ? quotient + 1n : quotient;
    return new FixedDecimal(neg && rounded !== 0n ? -rounded : rounded, targetScale);
  }

  toFixed(targetScale: number): string {
    const r = this.round(targetScale);
    const neg = r.unscaled < 0n;
    const absStr = absBigInt(r.unscaled).toString();
    if (targetScale === 0) {
      return `${neg ? '-' : ''}${absStr}`;
    }
    const padded = absStr.padStart(targetScale + 1, '0');
    const intPart = padded.slice(0, padded.length - targetScale);
    const fracPart = padded.slice(padded.length - targetScale);
    return `${neg ? '-' : ''}${intPart}.${fracPart}`;
  }

  toNumber(targetScale?: number): number {
    const str = targetScale !== undefined ? this.toFixed(targetScale) : this.toFixed(this.scale);
    const n = Number(str);
    return Object.is(n, -0) ? 0 : n;
  }
}
