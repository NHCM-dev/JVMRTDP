/** Local test fixture for the startup breakpoint walkthrough. */
public final class StartupDemo {
    private static final int PRICE = Integer.parseInt("25");

    static int price() {
        return PRICE;
    }

    public static void main(String[] args) {
        if (args.length > 0 && "--exception".equals(args[0])) {
            try {
                throw new StartupDemoFailure();
            } catch (StartupDemoFailure expected) {
                System.out.println("RECOVERED");
            }
        }
        System.out.println("READY " + price());
    }
}

final class StartupDemoFailure extends Exception {
    private static final long serialVersionUID = 1L;
}
