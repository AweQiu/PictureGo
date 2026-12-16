export const PICTURE_EDIT_MESSAGE_TYPE_ENUM = {
  INFO: 'INFO',
  ERROR: 'ERROR',
  ENTER_EDIT: 'ENTER_EDIT',
  EXIT_EDIT: 'EXIT_EDIT',
  EDIT_ACTION: 'EDIT_ACTION',
  SYNC_EDIT: 'SYNC_EDIT',
} as const

export const PICTURE_EDIT_MESSAGE_TYPE_MAP = {
  INFO: '发送通知',
  ERROR: '发送错误',
  ENTER_EDIT: '进入编辑状态',
  EXIT_EDIT: '退出编辑状态',
  EDIT_ACTION: '执行编辑操作',
  SYNC_EDIT: '同步编辑历史',
} as const

export const PICTURE_EDIT_ACTION_ENUM = {
  ZOOM_IN: 'ZOOM_IN',
  ZOOM_OUT: 'ZOOM_OUT',
  ROTATE_LEFT: 'ROTATE_LEFT',
  ROTATE_RIGHT: 'ROTATE_RIGHT',
  RESET: 'RESET',
} as const

export const PICTURE_EDIT_ACTION_MAP = {
  ZOOM_IN: '放大操作',
  ZOOM_OUT: '缩小操作',
  ROTATE_LEFT: '左旋操作',
  ROTATE_RIGHT: '右旋操作',
  RESET: '重置操作',
} as const

export type PictureEditMessageType =
  (typeof PICTURE_EDIT_MESSAGE_TYPE_ENUM)[keyof typeof PICTURE_EDIT_MESSAGE_TYPE_ENUM]
export type PictureEditAction =
  (typeof PICTURE_EDIT_ACTION_ENUM)[keyof typeof PICTURE_EDIT_ACTION_ENUM]

export interface PictureEditRequestMessage {
  type: PictureEditMessageType
  editAction?: PictureEditAction
}

export interface PictureEditActionRecord {
  seq?: number
  editAction: PictureEditAction
  userId?: string | null
  userName?: string | null
  ts?: number | string | null
}

export interface PictureEditResponseMessage {
  type: PictureEditMessageType
  message?: string | null
  editAction?: PictureEditAction | null
  user?: UserVO | null
  /** 编辑动作序号（EDIT_ACTION / SYNC_EDIT），同一图片内单调递增 */
  seq?: number | null
  /** 编辑历史（仅 SYNC_EDIT），按执行顺序排列 */
  history?: PictureEditActionRecord[] | null
}
