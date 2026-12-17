/** 后端统一响应包装 */
interface Result<T> {
  code: number
  data: T
  message: string
}

/** 分页结果 */
interface Page<T> {
  records: T[]
  total: number
  size: number
  current: number
  pages: number
}

/** 登录用户信息（后端 Long 序列化为字符串，id 用 string） */
interface LoginUserVO {
  id: string
  userAccount: string
  userName: string
  userAvatar: string
  userProfile: string
  userRole: string
  editTime: string
  createTime: string
  updateTime: string
}

/** 用户实体（管理端 getUserById 返回，含编辑时间） */
interface User {
  id: string
  userAccount: string
  userName: string
  userAvatar: string
  userProfile: string
  userRole: string
  editTime: string
  createTime: string
  updateTime: string
  isDelete: number
}

/** 用户视图（脱敏） */
interface UserVO {
  id: string
  userAccount: string
  userName: string
  userAvatar: string
  userProfile: string
  userRole: string
  createTime: string
}

interface UserLoginRequest {
  userAccount: string
  userPassword: string
}

interface UserRegisterRequest {
  userAccount: string
  userPassword: string
  checkPassword: string
}

interface UserAddRequest {
  userName?: string
  userAccount?: string
  userAvatar?: string
  userProfile?: string
  userRole?: string
}

interface UserUpdateRequest {
  id?: number | string
  userName?: string
  userAccount?: string
  userAvatar?: string
  userProfile?: string
  userRole?: string
}

interface UserQueryRequest {
  current?: number
  pageSize?: number
  sortField?: string
  sortOrder?: string
  id?: number | string
  userName?: string
  userAccount?: string
  userProfile?: string
  userRole?: string
}

interface DeleteRequest {
  id?: number | string
}

/** 图片（管理端，含审核字段） */
interface Picture {
  id: string
  url: string
  thumbnailUrl: string
  name: string
  introduction: string
  category: string
  tags: string
  reviewStatus: number
  reviewMessage: string
  reviewerId: string
  reviewTime: string
  picSize: number
  picWidth: number
  picHeight: number
  picScale: number
  picFormat: string
  picColor: string
  userId: string
  spaceId: number | string
  createTime: string
  editTime: string
  updateTime: string
  isDelete: number
}

/** 图片视图（展示用） */
interface PictureVO {
  id: string
  url: string
  thumbnailUrl: string
  name: string
  introduction: string
  category: string
  tags: string[]
  picSize: number
  picWidth: number
  picHeight: number
  picScale: number
  picFormat: string
  picColor: string
  userId: string
  spaceId: number | string
  createTime: string
  editTime: string
  updateTime: string
  userVO: UserVO
}

interface PictureQueryRequest {
  current?: number
  pageSize?: number
  sortField?: string
  sortOrder?: string
  id?: number | string
  name?: string
  introduction?: string
  category?: string
  tags?: string[]
  reviewStatus?: number
  reviewMessage?: string
  reviewerId?: number | string
  reviewTime?: string
  picSize?: number
  picWidth?: number
  picHeight?: number
  picScale?: number
  picFormat?: string
  searchText?: string
  userId?: number | string
  spaceId?: number | string
  isPublic?: boolean
  startEditTime?: string
  endEditTime?: string
}

interface PictureEditRequest {
  id?: number | string
  name?: string
  introduction?: string
  category?: string
  tags?: string[]
}

interface PictureEditByBatchRequest {
  pictureIdList?: Array<number | string>
  spaceId?: number | string
  category?: string
  tags?: string[]
  nameRule?: string
}

interface PictureUpdateRequest {
  id?: number | string
  name?: string
  introduction?: string
  category?: string
  tags?: string[]
}

interface PictureUploadRequest {
  id?: number | string
  url?: string
  name?: string
  introduction?: string
  category?: string
  tags?: string[]
  spaceId?: number | string
}

interface PictureUploadByBatchRequest {
  searchText?: string
  count?: number
  startIndex?: number
  urlList?: string[]
  namePrefix?: string
  category?: string
  tags?: string[]
}

interface BatchImagePreviewVO {
  index?: number
  url?: string
  thumbUrl?: string
}

interface SearchPictureByPictureRequest {
  pictureId?: number | string
}

interface SearchPictureByColorRequest {
  picColor?: string
  spaceId?: number | string
}

interface ImageSearchResult {
  thumbUrl?: string
  fromUrl?: string
}

interface PictureOutPaintingParameters {
  xScale?: number
  yScale?: number
}

interface CreatePictureOutPaintingTaskRequest {
  pictureId: number | string
  parameters?: PictureOutPaintingParameters
}

interface PictureOutPaintingTaskOutput {
  taskId?: string
  taskStatus?: string
  outputImageUrl?: string
  code?: string
  message?: string
}

interface CreatePictureOutPaintingTaskResponse {
  output?: PictureOutPaintingTaskOutput
  code?: string
  message?: string
  requestId?: string
}

interface GetPictureOutPaintingTaskResponse {
  output?: PictureOutPaintingTaskOutput
  requestId?: string
}

interface PictureReviewRequest {
  id?: number | string
  reviewStatus?: number
  reviewMessage?: string
}

interface PictureTagCategory {
  tags: string[]
  categories: string[]
}

/** 空间实体（管理端） */
interface Space {
  id: string
  spaceName: string
  spaceLevel: number
  spaceType: number
  maxSize: number
  maxCount: number
  totalSize: number
  totalCount: number
  userId: string
  createTime: string
  editTime: string
  updateTime: string
  isDelete: number
}

/** 空间视图（展示用） */
interface SpaceVO {
  id: string
  spaceName: string
  spaceLevel: number
  spaceType: number
  maxSize: number
  maxCount: number
  totalSize: number
  totalCount: number
  userId: string
  createTime: string
  editTime: string
  updateTime: string
  userVO: UserVO
  permissionList: string[]
}

/** 空间级别说明 */
interface SpaceLevel {
  value: number
  text: string
  maxCount: number
  maxSize: number
}

interface SpaceAddRequest {
  spaceName?: string
  spaceLevel?: number
  spaceType?: number
  /** 管理员为指定用户创建空间时携带 */
  userId?: number | string
}

type SpaceRole = 'viewer' | 'editor' | 'admin'

interface SpaceUserVO {
  id: string
  spaceId: string
  userId: string
  spaceRole: SpaceRole
  createTime: string
  updateTime: string
  user: UserVO
  space: SpaceVO
}

interface SpaceUserAddRequest {
  spaceId?: number | string
  userId?: number | string
  spaceRole?: SpaceRole
}

interface SpaceUserQueryRequest {
  id?: number | string
  spaceId?: number | string
  userId?: number | string
  spaceRole?: SpaceRole
}

interface SpaceUserEditRequest {
  id: number | string
  spaceRole: Exclude<SpaceRole, 'admin'>
}

interface SpaceEditRequest {
  id?: number | string
  spaceName?: string
}

interface SpaceUpdateRequest {
  id?: number | string
  spaceName?: string
  spaceLevel?: number
  maxSize?: number
  maxCount?: number
}

interface SpaceQueryRequest {
  current?: number
  pageSize?: number
  sortField?: string
  sortOrder?: string
  id?: number | string
  userId?: number | string
  spaceName?: string
  spaceLevel?: number
  spaceType?: number
}

interface SpaceAnalyzeRequest {
  spaceId?: number | string
  queryPublic?: boolean
  queryAll?: boolean
}

interface SpaceUsageAnalyzeResponse {
  usedSize?: number
  maxSize?: number
  sizeUsageRatio?: number
  usedCount?: number
  maxCount?: number
  countUsageRatio?: number
}

interface SpaceCategoryAnalyzeResponse {
  category?: string
  count?: number
  totalSize?: number
}

interface SpaceTagAnalyzeResponse {
  tag?: string
  count?: number
}

interface SpaceSizeAnalyzeResponse {
  sizeRange?: string
  count?: number
}

interface SpaceUserAnalyzeRequest extends SpaceAnalyzeRequest {
  userId?: number | string
  timeDimension?: 'day' | 'week' | 'month'
}

interface SpaceUserAnalyzeResponse {
  period?: string
  count?: number
}

interface SpaceRankAnalyzeRequest {
  topN?: number
}
