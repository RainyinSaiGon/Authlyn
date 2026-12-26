import { useId } from 'react';
import { useController, type Control, type FieldPath, type FieldValues } from 'react-hook-form';

interface FormTextAreaProps<TValues extends FieldValues> {
  control: Control<TValues>;
  name: FieldPath<TValues>;
  label: string;
  hint: string;
}

/** Several short values, one per line, bound to a string field of a react-hook-form form. */
export function FormTextArea<TValues extends FieldValues>({ control, name, label, hint }: FormTextAreaProps<TValues>) {
  const { field, fieldState } = useController({ control, name });
  const id = useId();
  const error = fieldState.error?.message;
  return (
    <div className="field">
      <label htmlFor={id}>{label}</label>
      <textarea
        id={id}
        rows={3}
        spellCheck={false}
        className="font-mono"
        aria-invalid={error ? true : undefined}
        aria-describedby={`${id}-message`}
        {...field}
      />
      <div id={`${id}-message`} className={`hint${error ? ' err' : ''}`}>{error ?? hint}</div>
    </div>
  );
}
