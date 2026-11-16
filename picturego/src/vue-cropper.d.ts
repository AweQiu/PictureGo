declare module 'vue-cropper' {
  import type { DefineComponent } from 'vue'

  export const VueCropper: DefineComponent<
    {
      img: string
      outputType?: string
      autoCrop?: boolean
      centerBox?: boolean
      canScale?: boolean
      info?: boolean
      full?: boolean
      maxImgSize?: number
      mode?: string
    },
    Record<string, never>,
    Record<string, unknown>
  >
}
