import { onBeforeUnmount, onMounted, ref, type Ref } from 'vue'

/** So weit vor dem sichtbaren Bereich gilt ein Teil einer langen Liste schon als nah. */
const MARGIN = '600px'

/** Wird wahr, sobald das Element in die Nähe des sichtbaren Bereichs kommt, und bleibt es dann. */
export function useNear(element: Readonly<Ref<HTMLElement | null>>): Ref<boolean> {
  const near = ref(typeof IntersectionObserver === 'undefined')
  let observer: IntersectionObserver | undefined
  onMounted(() => {
    if (near.value || !element.value) return
    observer = new IntersectionObserver((entries) => {
      if (!entries.some((e) => e.isIntersecting)) return
      near.value = true
      observer?.disconnect()
    }, { rootMargin: MARGIN })
    observer.observe(element.value)
  })
  onBeforeUnmount(() => observer?.disconnect())
  return near
}
