import { mapApiError } from '#lib/api/client.ts';

type FieldErrors<T extends Record<string, unknown>> = Partial<Record<keyof T, string>>;

interface CreateFormOptions<T extends Record<string, unknown>> {
  initialValues: T;
  validate?: (values: T) => FieldErrors<T>;
  onSubmit: (values: T) => Promise<void>;
  fallbackError?: string;
}

export function createForm<T extends Record<string, unknown>>(options: CreateFormOptions<T>) {
  let values = $state<T>({ ...options.initialValues });
  let errors = $state<FieldErrors<T>>({});
  let formError = $state<string | null>(null);
  let submitting = $state(false);

  function clearErrors() {
    errors = {};
    formError = null;
  }

  function setFieldError(field: keyof T, message: string) {
    errors = { ...errors, [field]: message };
  }

  function applyApiError(err: unknown, fallback = options.fallbackError ?? 'Request failed.') {
    const mapped = mapApiError(err, fallback);
    formError = mapped.message;
    if (mapped.field && mapped.field in values) {
      const key = mapped.field as keyof T;
      errors = { ...errors, [key]: mapped.fieldMessage ?? mapped.message };
    }
    return mapped;
  }

  async function submit(event?: SubmitEvent) {
    event?.preventDefault();
    clearErrors();

    if (options.validate) {
      const validationErrors = options.validate(values);
      if (Object.keys(validationErrors).length > 0) {
        errors = validationErrors;
        formError = Object.values(validationErrors)[0] ?? 'Check the form fields.';
        return;
      }
    }

    submitting = true;
    try {
      await options.onSubmit({ ...values });
    } catch (err) {
      applyApiError(err);
    } finally {
      submitting = false;
    }
  }

  function reset(nextValues?: Partial<T>) {
    values = { ...options.initialValues, ...nextValues };
    clearErrors();
  }

  return {
    get values() {
      return values;
    },
    get errors() {
      return errors;
    },
    get formError() {
      return formError;
    },
    get submitting() {
      return submitting;
    },
    clearErrors,
    setFieldError,
    applyApiError,
    submit,
    reset
  };
}
