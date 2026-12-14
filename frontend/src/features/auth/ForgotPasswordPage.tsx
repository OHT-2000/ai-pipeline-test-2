import { Alert } from '../../components/ui/Alert';
import { AppLink } from '../../components/ui/AppLink';
import { Button } from '../../components/ui/Button';
import { FormField } from '../../components/ui/FormField';
import { Input } from '../../components/ui/Input';

export function ForgotPasswordPage() {
  return (
    <div className="mx-auto flex max-w-[420px] flex-col gap-6">
      <h1 className="text-3xl">Reset your password</h1>
      <Alert variant="info" title="Password reset is not available yet">
        This release provides the application shell only. Password reset arrives with a later
        feature.
      </Alert>
      <form className="flex flex-col gap-4" onSubmit={(event) => event.preventDefault()} noValidate>
        <FormField id="forgot-email" label="Email" required help="We would send a reset link to this address.">
          <Input id="forgot-email" name="email" type="email" autoComplete="email" aria-describedby="forgot-email-help" />
        </FormField>
        <Button type="submit" disabled>
          Send reset link
        </Button>
      </form>
      <AppLink to="/login">Back to log in</AppLink>
    </div>
  );
}
