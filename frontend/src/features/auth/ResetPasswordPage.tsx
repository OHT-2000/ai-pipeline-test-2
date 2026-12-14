import { Alert } from '../../components/ui/Alert';
import { AppLink } from '../../components/ui/AppLink';
import { Button } from '../../components/ui/Button';
import { FormField } from '../../components/ui/FormField';
import { PasswordInput } from '../../components/ui/PasswordInput';

export function ResetPasswordPage() {
  return (
    <div className="mx-auto flex max-w-[420px] flex-col gap-6">
      <h1 className="text-3xl">Choose a new password</h1>
      <Alert variant="info" title="Password reset is not available yet">
        This release provides the application shell only. Password reset arrives with a later
        feature.
      </Alert>
      <form className="flex flex-col gap-4" onSubmit={(event) => event.preventDefault()} noValidate>
        <FormField id="reset-password" label="New password" required>
          <PasswordInput id="reset-password" name="newPassword" autoComplete="new-password" />
        </FormField>
        <Button type="submit" disabled>
          Save new password
        </Button>
      </form>
      <AppLink to="/login">Back to log in</AppLink>
    </div>
  );
}
