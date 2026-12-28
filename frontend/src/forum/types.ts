/** Antworten von `/api/v1/forum`, siehe ForumReader. */
export interface Me { id: number; name: string; staff: boolean; moderates: boolean; locked: boolean }
export interface Info { me: Me | null; open: boolean; guests: boolean; game: string | null; title: number; text: number }
export interface Author { id: number | null; name: string; team: boolean; alliance: string | null; discord: boolean }
export interface Topic {
  id: number; boardId: number; board: string; title: string; author: Author; createdAt: string; pinned: boolean; closed: boolean
  replies: number; lastPost: number; lastAuthor: Author | null; lastAt: string; unread: boolean
}
export interface Board { id: number; name: string; description: string; teamOnly: boolean; topics: number; posts: number; unread: number; latest: Topic | null }
export interface Post {
  id: number; author: Author; text: string; createdAt: string; editedAt: string | null; opening: boolean; fromDiscord: boolean; deleted: boolean
  link: string | null; mine: boolean; edit: boolean; posts: number
}
export interface Home { boards: Board[]; latest: Topic[]; topics: number; posts: number; version: number }
export interface BoardPage { board: Board; topics: Topic[]; page: number; pages: number; version: number }
export interface TopicPage { topic: Topic; following: boolean; posts: Post[]; page: number; pages: number; version: number }
export interface Hit { postId: number; topicId: number; title: string; board: string; author: Author; at: string; text: string }
export interface Place { id: number; topicId: number; page: number }
export interface TopicChange { title?: string; board?: number; pinned?: boolean; closed?: boolean }
