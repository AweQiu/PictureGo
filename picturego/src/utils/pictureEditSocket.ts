import {
  PICTURE_EDIT_ACTION_ENUM,
  PICTURE_EDIT_MESSAGE_TYPE_ENUM,
  type PictureEditAction,
  type PictureEditMessageType,
  type PictureEditRequestMessage,
  type PictureEditResponseMessage,
} from '../constants/pictureEdit'

const messageTypes = Object.values(PICTURE_EDIT_MESSAGE_TYPE_ENUM) as string[]
const editActions = Object.values(PICTURE_EDIT_ACTION_ENUM) as string[]

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null
}

function isPictureEditMessageType(value: unknown): value is PictureEditMessageType {
  return typeof value === 'string' && messageTypes.includes(value)
}

function isPictureEditAction(value: unknown): value is PictureEditAction {
  return typeof value === 'string' && editActions.includes(value)
}

function isPictureEditUser(value: unknown): value is UserVO {
  if (!isRecord(value) || typeof value.id !== 'string') return false
  return (
    (value.userName === undefined || value.userName === null || typeof value.userName === 'string') &&
    (value.userAccount === undefined ||
      value.userAccount === null ||
      typeof value.userAccount === 'string')
  )
}

export function parsePictureEditResponseMessage(data: unknown): PictureEditResponseMessage {
  if (typeof data !== 'string') throw new Error('协同编辑消息格式无效')
  const parsed: unknown = JSON.parse(data)
  if (!isRecord(parsed) || !isPictureEditMessageType(parsed.type)) {
    throw new Error('收到未知的协同编辑消息类型')
  }
  if (
    parsed.message !== undefined &&
    parsed.message !== null &&
    typeof parsed.message !== 'string'
  ) {
    throw new Error('协同编辑消息内容格式无效')
  }
  if (
    parsed.editAction !== undefined &&
    parsed.editAction !== null &&
    !isPictureEditAction(parsed.editAction)
  ) {
    throw new Error('收到未知的图片编辑动作')
  }
  if (parsed.user !== undefined && parsed.user !== null && !isPictureEditUser(parsed.user)) {
    throw new Error('协同编辑用户信息格式无效')
  }
  return {
    type: parsed.type,
    ...(typeof parsed.message === 'string' ? { message: parsed.message } : {}),
    ...(isPictureEditAction(parsed.editAction) ? { editAction: parsed.editAction } : {}),
    ...(isPictureEditUser(parsed.user) ? { user: parsed.user } : {}),
  }
}

export function createPictureEditWebSocket(pictureId: number | string): WebSocket {
  const url = new URL('/picgo/ws/picture/edit', window.location.origin)
  url.protocol = window.location.protocol === 'https:' ? 'wss:' : 'ws:'
  url.searchParams.set('pictureId', String(pictureId))
  return new WebSocket(url)
}

export function sendPictureEditMessage(
  socket: WebSocket | null,
  type: PictureEditMessageType,
  editAction?: PictureEditAction,
): boolean {
  if (!socket || socket.readyState !== WebSocket.OPEN) return false
  const payload: PictureEditRequestMessage = { type, editAction }
  socket.send(JSON.stringify(payload))
  return true
}
