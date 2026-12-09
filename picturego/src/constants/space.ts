export const PUBLIC_SPACE_ID = 0

export function isPublicSpaceId(spaceId: number | string | null | undefined) {
  return spaceId === PUBLIC_SPACE_ID || spaceId === String(PUBLIC_SPACE_ID)
}
