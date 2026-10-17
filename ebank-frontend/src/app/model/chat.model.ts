export interface ChatMessage {
  role: 'user' | 'bot';
  /** Plain text for the user, markdown for the bot. */
  text: string;
  /** True when the text is an error message instead of an answer. */
  error?: boolean;
}
