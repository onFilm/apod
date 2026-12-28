export type VideoRenderMode = 'video-file' | 'iframe' | 'external';

const DIRECT_VIDEO_PATTERN = /\.(mp4|webm|ogv|ogg)(\?.*|#.*)?$/i;
const EMBEDDABLE_IFRAME_PATTERN = /^https?:\/\/(www\.)?(youtube\.com\/embed\/|youtube-nocookie\.com\/embed\/|player\.vimeo\.com\/video\/)/i;

/**
 * Classifies an APOD video URL so direct video files use <video>,
 * known embed providers use <iframe>, and other sites open externally
 * instead of failing with X-Frame-Options: sameorigin.
 */
export function getVideoRenderMode(url: string | null | undefined): VideoRenderMode {
  if (!url) {
    return 'external';
  }
  const trimmed = url.trim();
  if (DIRECT_VIDEO_PATTERN.test(trimmed)) {
    return 'video-file';
  }
  if (EMBEDDABLE_IFRAME_PATTERN.test(trimmed)) {
    return 'iframe';
  }
  return 'external';
}
