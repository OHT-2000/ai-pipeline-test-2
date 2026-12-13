import { Alert } from '../../components/ui/Alert';
import { AppLink } from '../../components/ui/AppLink';
import { Button } from '../../components/ui/Button';
import { FormField } from '../../components/ui/FormField';
import { Input } from '../../components/ui/Input';
import { PasswordInput } from '../../components/ui/PasswordInput';

export function RegisterPage() {
  return (
    <div className="mx-auto flex max-w-[420px] flex-col gap-6">
      <div className="flex flex-col gap-2">
        <h1 className="text-3xl">Create an account</h1>
        <p className="text-base text-text">
          Registration lets you buy, sell and follow your orders.
        </p>
      </div>
      <Alert variant="info" title="Registration is not available yet">
        This release provides the application shell only. Registration arrives with a later
        feature.
      </Alert>
      <form className="flex flex-col gap-4" onSubmit={(event) => event.preventDefault()} noValidate>
        <FormField id="register-name" label="Display name" required>
          <Input id="register-name" name="displayName" autoComplete="name" />
        </FormField>
        <FormField id="register-email" label="Email" required>
          <Input id="register-email" name="email" type="email" autoComplete="email" />
        </FormField>
        <FormField id="register-password" label="Password" required>
          <PasswordInput
            id="register-password"
            name="password"
            autoComplete="new-password"
          />
        </FormField>
        <Button type="submit" disabled>
          Create account
        </Button>
      </form>
      <AppLink to="/login">Already have an account? Log in</AppLink>
    </div>
  );
}
