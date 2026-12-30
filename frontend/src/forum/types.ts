/** Antworten von `/api/v1/forum`, siehe ForumReader. */
export interface Me { id: number; name: string; staff: boolean; moderates: boolean; locked: boolean }
export interface Info { me: Me | null; open: boolean; guests: boolean; game: string | null; title: number; text: number }
export interface Author { id: number | null; name: string; team: boolean; alliance: string | null; discord: boolean }
/** `team`: vergibt nur das Team. `server`: hat auf Discord ein eigenes Emoji des Servers. */
export interface Tag { id: number; name: string; emoji: string; team: boolean; server: boolean }
export interface Topic {
  id: number; boardId: number; board: string; title: string; author: Author; createdAt: string; pinned: boolean; closed: boolean
  replies: number; lastPost: number; lastAuthor: Author | null; lastAt: string; unread: boolean; tags: Tag[]
}
export interface Board { id: number; name: string; description: string; teamOnly: boolean; topics: number; posts: number; unread: number; latest: Topic | null; tags?: Tag[]; tagRequired?: boolean }
export interface Post {
  id: number; author: Author; text: string; createdAt: string; editedAt: string | null; opening: boolean; fromDiscord: boolean; deleted: boolean
  link: string | null; mine: boolean; edit: boolean; posts: number
}
export interface Home { boards: Board[]; latest: Topic[]; topics: number; posts: number; version: number }
/** `count`: so viele Themen passen zur gewählten Markierung. */
export interface BoardPage { board: Board; topics: Topic[]; count: number; page: number; pages: number; version: number }
/** `closing`: Das Team fragt, ob das Thema geschlossen werden kann. Das sehen nur der Verfasser und das Team. */
export interface TopicPage {
  topic: Topic; following: boolean; posts: Post[]; page: number; pages: number; version: number
  closing?: { at: string; by?: string } | null; marks: Tag[]
}
export interface Hit { postId: number; topicId: number; title: string; board: string; author: Author; at: string; text: string }
export interface Place { id: number; topicId: number; page: number }
export interface TopicChange { title?: string; board?: number; pinned?: boolean; closed?: boolean; tags?: number[] }
