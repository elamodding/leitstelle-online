import { describe, expect, it } from 'vitest'
import { AI_PROVIDERS, preferredModel, providerOf } from '@/admin/ai'

describe('Anbieter der KI', () => {
  const url = (key: string) => AI_PROVIDERS.find((p) => p.key === key)!.url
  it('schlägt je Anbieter ein kleines Sprachmodell vor', () => {
    expect(preferredModel(url('gemini'), ['gemini-2.5-flash', 'gemini-2.5-flash-lite', 'gemini-3.1-flash-lite', 'gemini-embedding-001'])).toBe('gemini-3.1-flash-lite')
    expect(preferredModel(url('groq'), ['whisper-large-v3', 'openai/gpt-oss-120b'])).toBe('openai/gpt-oss-120b')
    expect(preferredModel('https://ki.example.org/v1', ['a'])).toBe('')
  })
  it('erkennt den Anbieter an der Adresse', () => {
    expect(providerOf(`${url('mistral')}/`)?.key).toBe('mistral')
    expect(providerOf('https://ki.example.org/v1')).toBeUndefined()
  })
})
