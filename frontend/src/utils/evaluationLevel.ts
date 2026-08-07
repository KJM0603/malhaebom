export type Level = '개선 필요' | '부분 수행' | '잘함' | '판단 불가';

export function toLevel(speechScore: string): Level {
  if (['잘함', '매우 잘함', '우수', 'strong', 'STRONG'].includes(speechScore)) return '잘함';
  if (['부분수행', '부분 수행', '보통', 'partial', 'PARTIAL'].includes(speechScore)) {
    return '부분 수행';
  }
  if (['판단불가', '판단 불가', 'not_assessable', 'NOT_ASSESSABLE'].includes(speechScore)) {
    return '판단 불가';
  }
  return '개선 필요';
}
