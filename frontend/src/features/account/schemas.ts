import { z } from 'zod';

/** The backend trims the name too, and clears it when it is blank. */
export const profileSchema = z.object({
  displayName: z.string().trim().max(120, { error: 'Use 120 characters or fewer' }),
});

export type ProfileValues = z.infer<typeof profileSchema>;
