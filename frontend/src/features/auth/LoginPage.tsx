import { Alert } from '../../components/ui/Alert';
import { AppLink } from '../../components/ui/AppLink';
import { Button } from '../../components/ui/Button';
import { FormField, fieldDescriptionIds } from '../../components/ui/FormField';
import { Input } from '../../components/ui/Input';
import { PasswordInput } from '../../components/ui/PasswordInput';

export function LoginPage() {
  const emailHelp = 'Use the email address for your account.';
  const passwordHelp = 'Passwords are case sensitive.';
  return (
    <div className="mx-auto flex max-w-[420px] flex-col gap-6">
      <div className="flex flex-col gap-2">
        <h1 className="text-3xl">Log in</h1>
        <p className="text-base text-text">
          Sign in to manage your listings, orders and inquiries.
        </p>
      </div>
      <Alert variant="info" title="Sign-in is not available yet">
        This release provides the application shell only. Authentication and sessions arrive with a
        later feature.
      </Alert>
      <form className="flex flex-col gap-4" onSubmit={(event) => event.preventDefault()} noValidate>
        <FormField id="login-email" label="Email" required help={emailHelp}>
          <Input
            id="login-email"
            name="email"
            type="email"
            autoComplete="email"
            aria-describedby={fieldDescriptionIds('login-email', { help: emailHelp })}
          />
        </FormField>
        <FormField id="login-password" label="Password" required help={passwordHelp}>
          <PasswordInput
            id="login-password"
            name="password"
            autoComplete="current-password"
            aria-describedby={fieldDescriptionIds('login-password', { help: passwordHelp })}
          />
        </FormField>
        <Button type="submit" disabled>
          Log in
        </Button>
      </form>
      <div className="flex flex-wrap justify-between gap-3 text-sm">
        <AppLink to="/forgot-password">Forgot password?</AppLink>
        <AppLink to="/register">Create an account</AppLink>
      </div>
    </div>
  );
}
