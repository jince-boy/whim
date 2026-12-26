interface ChallengeBase {
  id: string
  width: number
  height: number
  background: string
  expiresIn: number
}

export type CaptchaChallenge = ChallengeBase &
  (
    | {
        type: 'SLIDER' | 'ROTATE' | 'CONCAT'
        piece: string
        pieceWidth: number
        prompt: null
        clickCount: null
      }
    | {
        type: 'WORD_CLICK' | 'ICON_CLICK'
        prompt: string
        clickCount: number
        piece: null
        pieceWidth: null
      }
  )

export interface CaptchaProps {
  puzzle: CaptchaChallenge
  busy: boolean
  expired: boolean
}

export interface CaptchaPoint {
  x: number
  y?: number
  time: number
}

export interface CaptchaAnswer {
  id: string
  track: CaptchaPoint[]
}
