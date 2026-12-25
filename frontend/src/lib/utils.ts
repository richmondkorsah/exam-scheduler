import { clsx, type ClassValue } from 'clsx'
import { extendTailwindMerge } from 'tailwind-merge'

/*
 * `text-note` is a size (index.css), but tailwind-merge can't know that and
 * reads it as a colour. Untold, it drops `text-note` whenever a colour such as
 * `text-warning` comes after it, and badges come out at full size.
 */
const twMerge = extendTailwindMerge({
  extend: { classGroups: { 'font-size': [{ text: ['note'] }] } },
})

/** Merges class names, letting a caller's utility win over a component default. */
export function cn(...inputs: ClassValue[]) {
  return twMerge(clsx(inputs))
}
