package Reefer;

import java.awt.geom.Point2D;
import java.util.Random;

/**
 * Handles robot movement for one-on-one and melee rounds.
 *
 * @author David O Neill 0813001
 * @version 0.1
 */
public final class Movement {
  /** Scale applied to a random double when choosing one-on-one velocity. */
  private static final double RANDOM_SPEED_SCALE = 30.0;

  /** Bound used when picking a random turn-angle multiplier. */
  private static final int TURN_ANGLE_RANDOM_BOUND = 4;

  /** Bound used when picking a random distance divisor. */
  private static final int DISTANCE_RANDOM_BOUND = 5;

  /** Distance added when ramming a disabled enemy. */
  private static final double RAM_DISTANCE_BUFFER = 10.0;

  /** Radar spin used while ramming. */
  private static final double RADAR_SPIN = Double.POSITIVE_INFINITY;

  /** Game ticks between melee direction changes against a stopped enemy. */
  private static final long MELEE_STOP_DIRECTION_INTERVAL = 20L;

  /** Game ticks between one-on-one direction changes against a stopped enemy. */
  private static final long STOPPED_ENEMY_DIRECTION_INTERVAL = 20L;

  /** Game ticks between one-on-one turn adjustments while circling. */
  private static final long CIRCLE_TURN_INTERVAL = 50L;

  /** Perpendicular offset in degrees used for strafing. */
  private static final double PERPENDICULAR_DEGREES = 90.0;

  /** Turn bias in degrees applied while strafing. */
  private static final double STRAFE_TURN_BIAS = 15.0;

  /** Ahead distance used while strafing. */
  private static final double STRAFE_AHEAD_DISTANCE = 20.0;

  /** Divisor applied to enemy distance when dodging. */
  private static final double DODGE_DISTANCE_DIVISOR = 4.0;

  /** Extra distance added when dodging or circling. */
  private static final double DISTANCE_BUFFER = 25.0;

  /** Inclusive upper bound of the energy drop treated as a shot. */
  private static final double SHOT_ENERGY_DROP_MAX = 3.0;

  /** Distance used when reversing after a collision. */
  private static final double COLLISION_REVERSE_DISTANCE = 100.0;

  /** Full circle in degrees. */
  private static final double FULL_CIRCLE_DEGREES = 360.0;

  /** Half circle in degrees. */
  private static final double HALF_CIRCLE_DEGREES = 180.0;

  /** Negative half circle in degrees. */
  private static final double NEGATIVE_HALF_CIRCLE_DEGREES = -180.0;

  /** Heading error above which go-to travel reverses. */
  private static final double REVERSE_HEADING_DEGREES = 90.0;

  /** Random range used for the wall-avoidance offset. */
  private static final int WALL_OFFSET_RANDOM_RANGE = 200;

  /** Largest wall-avoidance offset. */
  private static final int MAX_WALL_OFFSET = 100;

  /** Smallest wall-avoidance offset. */
  private static final int MIN_WALL_OFFSET = 50;

  /** Movement mode that strafes in a zig zag. */
  private static final int MOVE_STRAFE = 1;

  /** Movement mode that circles the enemy. */
  private static final int MOVE_CIRCLE = 2;

  /** Movement mode that rams a disabled enemy. */
  private static final int MOVE_RAM = 3;

  /** Number of remaining enemies that selects one-on-one movement. */
  private static final int ONE_ON_ONE_ENEMIES = 1;

  /** Maximum velocity used for ramming and as the default cap. */
  private static final double MAX_VELOCITY = 8.0;

  /** Minimum turn angle used for one-on-one movement. */
  private static final double MIN_TURN_ANGLE = 10.0;

  /** Maximum turn angle used for one-on-one movement. */
  private static final double MAX_TURN_ANGLE = 45.0;

  /** Forward movement. */
  private static final int DIRECTION_FORWARD = 1;

  /** Reverse movement. */
  private static final int DIRECTION_REVERSE = -1;

  /** Sign or magnitude of travel: {@code 1} forward, {@code -1} reverse. */
  private int moveDirection;

  /** Velocity cap used for one-on-one movement. */
  private final double maxVelocity = MAX_VELOCITY;

  /** Smallest random turn angle used for one-on-one movement. */
  private final double minTurnAngle = MIN_TURN_ANGLE;

  /** Largest random turn angle used for one-on-one movement. */
  private final double maxTurnAngle = MAX_TURN_ANGLE;

  /** Robot that receives movement commands. */
  private robocode.AdvancedRobot owner;

  /** Debugger used to paint the current position. */
  private GraphicalDebugger paint;

  /** Whether the robot is currently avoiding a wall. */
  private boolean nearWall = false;

  /** Creates an unconfigured movement helper. */
  public Movement() {
    // Reefer uses the two-argument constructor.
  }

  /**
   * Creates a movement helper bound to a robot and debugger.
   *
   * @param myRobot robot that receives movement commands
   * @param painterObject debugger used to paint the current position
   */
  public Movement(final robocode.AdvancedRobot myRobot, final GraphicalDebugger painterObject) {
    this.owner = myRobot;
    this.paint = painterObject;
    this.moveDirection = DIRECTION_FORWARD;
  }

  /** Randomizes the move direction, backwards or forwards. */
  private void changeMovementTrajectory() {
    Random directionSource = new Random();
    boolean direction = directionSource.nextBoolean();
    if (direction) {
      this.moveDirection = DIRECTION_FORWARD;
    } else {
      this.moveDirection = DIRECTION_REVERSE;
    }
  }

  /**
   * Calls the movement style that matches the number of remaining enemies.
   *
   * @param mov movement type used for one-on-one movement
   * @param enemy current enemy
   */
  public void move(final int mov, final Enemy enemy) {
    if (this.owner.getOthers() == ONE_ON_ONE_ENEMIES) {
      this.doOneOne(mov, enemy);
    } else {
      this.doMelee(enemy);
    }
  }

  /**
   * Rams a disabled enemy.
   *
   * @param enemy current enemy
   */
  public void ram(final Enemy enemy) {
    this.owner.setMaxVelocity(MAX_VELOCITY);
    this.owner.setTurnRight(enemy.getBearing());
    this.owner.ahead(enemy.getDistance() + RAM_DISTANCE_BUFFER);
    this.owner.execute();
    this.owner.setTurnRadarRight(RADAR_SPIN);
  }

  /**
   * Handles melee movement.
   *
   * @param enemy current enemy
   */
  private void doMelee(final Enemy enemy) {
    this.paint.paintCurrentPosition();

    this.isNearWall();
    if (this.nearWall) {
      return;
    }

    double changeInEnergy = enemy.getPreviousEnergy() - enemy.getEnergy();

    if (enemy.getVelocity() == 0) {
      if (this.owner.getTime() % MELEE_STOP_DIRECTION_INTERVAL == 0) {
        this.moveDirection *= DIRECTION_REVERSE;
      }
      this.owner.setTurnRight(
          (enemy.getBearing() + PERPENDICULAR_DEGREES) - (STRAFE_TURN_BIAS * this.moveDirection));
      this.owner.setAhead(STRAFE_AHEAD_DISTANCE * this.moveDirection);
    } else if (changeInEnergy > 0 && changeInEnergy <= SHOT_ENERGY_DROP_MAX) {
      this.moveDirection *= DIRECTION_REVERSE;
      this.owner.setAhead(
          (enemy.getDistance() / DODGE_DISTANCE_DIVISOR + DISTANCE_BUFFER) * this.moveDirection);
    } else {
      this.owner.setTurnRight(
          (enemy.getBearing() + PERPENDICULAR_DEGREES) - (STRAFE_TURN_BIAS * this.moveDirection));
      this.owner.setAhead(STRAFE_AHEAD_DISTANCE * this.moveDirection);
    }
    enemy.setPreviousEnergy(enemy.getEnergy());
  }

  /**
   * Handles one-on-one movement.
   *
   * @param mov movement type
   * @param enemy current enemy
   */
  private void doOneOne(final int mov, final Enemy enemy) {
    this.paint.paintCurrentPosition();

    this.isNearWall();
    if (this.nearWall) {
      return;
    }

    Random random = new Random();

    double speed = Math.min(random.nextDouble() * RANDOM_SPEED_SCALE, this.maxVelocity);
    this.owner.setMaxVelocity(speed);

    double turnAngle =
        Math.min(
            this.maxTurnAngle * random.nextDouble(),
            this.minTurnAngle * random.nextInt(TURN_ANGLE_RANDOM_BOUND));

    double angleDirection =
        (enemy.getBearing() + PERPENDICULAR_DEGREES) - (turnAngle * this.moveDirection);

    double distance =
        (enemy.getDistance() / random.nextInt(DISTANCE_RANDOM_BOUND) + DISTANCE_BUFFER)
            * this.moveDirection;

    double changeInEnergy = enemy.getPreviousEnergy() - enemy.getEnergy();
    Point2D.Double point = new Point2D.Double(this.owner.getX(), this.owner.getY());

    if (mov == MOVE_STRAFE) {
      this.owner.setTurnRight(angleDirection);
      if (changeInEnergy > 0 && changeInEnergy <= SHOT_ENERGY_DROP_MAX) {
        MotionTracker.addDodgePoint(point);
        this.changeMovementTrajectory();
        this.owner.setAhead(distance);
        this.owner.execute();
      }
    } else if (mov == MOVE_CIRCLE) {
      if (enemy.getVelocity() == 0) {
        if (this.owner.getTime() % STOPPED_ENEMY_DIRECTION_INTERVAL == 0) {
          this.owner.setTurnRight(angleDirection);
          this.changeMovementTrajectory();
        }
        this.owner.setAhead(STRAFE_AHEAD_DISTANCE * this.moveDirection);
        this.owner.execute();
      } else if (changeInEnergy > 0 && changeInEnergy <= SHOT_ENERGY_DROP_MAX) {
        MotionTracker.addDodgePoint(point);
        this.changeMovementTrajectory();
        this.owner.setAhead(distance);
        this.owner.execute();
      } else {
        if (this.owner.getTime() % CIRCLE_TURN_INTERVAL == 0) {
          this.owner.setTurnRight(angleDirection);
        }
        this.owner.setAhead(STRAFE_AHEAD_DISTANCE * this.moveDirection);
        this.owner.execute();
      }
    } else if (mov == MOVE_RAM) {
      this.owner.setMaxVelocity(MAX_VELOCITY);
      this.owner.setTurnRight(enemy.getBearing());
      this.owner.ahead(enemy.getDistance() + RAM_DISTANCE_BUFFER);
      this.owner.execute();
    }
    enemy.setPreviousEnergy(enemy.getEnergy());
  }

  /** Stops, then reverses away from a wall. */
  public void hitWall() {
    this.owner.stop();
    this.owner.ahead(COLLISION_REVERSE_DISTANCE * this.moveDirection * DIRECTION_REVERSE);
    this.owner.execute();
  }

  /** Stops, then reverses away from another robot. */
  public void hitRobot() {
    this.owner.stop();
    this.owner.setAhead(COLLISION_REVERSE_DISTANCE * this.moveDirection * DIRECTION_REVERSE);
    this.owner.execute();
  }

  /**
   * Returns the absolute bearing from a source point to a destination point.
   *
   * @param source source point
   * @param target destination point
   * @return heading in degrees
   */
  private double absoluteBearing(final Point2D source, final Point2D target) {
    return Math.toDegrees(Math.atan2(target.getX() - source.getX(), target.getY() - source.getY()));
  }

  /**
   * Returns the shortest signed angle for a heading.
   *
   * @param angle heading in degrees
   * @return normalized angle in degrees
   */
  private double normalRelativeAngle(final double angle) {
    double relativeAngle = angle % FULL_CIRCLE_DEGREES;
    if (relativeAngle <= NEGATIVE_HALF_CIRCLE_DEGREES) {
      return HALF_CIRCLE_DEGREES + (relativeAngle % HALF_CIRCLE_DEGREES);
    } else if (relativeAngle > HALF_CIRCLE_DEGREES) {
      return NEGATIVE_HALF_CIRCLE_DEGREES + (relativeAngle % HALF_CIRCLE_DEGREES);
    } else {
      return relativeAngle;
    }
  }

  /**
   * Returns this robot's current location.
   *
   * @return current battlefield coordinates
   */
  private Point2D.Double getRobotLocation() {
    return new Point2D.Double(this.owner.getX(), this.owner.getY());
  }

  /**
   * Turns and moves toward a battlefield point.
   *
   * @param point destination
   */
  private void goTo(final Point2D.Double point) {
    double distance = this.getRobotLocation().distance(point);
    double angle =
        this.normalRelativeAngle(
            this.absoluteBearing(this.getRobotLocation(), point) - this.owner.getHeading());
    if (Math.abs(angle) > REVERSE_HEADING_DEGREES) {
      distance *= DIRECTION_REVERSE;
      if (angle > 0.0) {
        angle -= HALF_CIRCLE_DEGREES;
      } else {
        angle += HALF_CIRCLE_DEGREES;
      }
    }
    this.owner.setTurnRight(angle);
    this.owner.setAhead(distance);
  }

  /** Detects a nearby wall and, when needed, drives away from it. */
  private void isNearWall() {
    double battleFieldWidth = this.owner.getBattleFieldWidth();
    double battleFieldHeight = this.owner.getBattleFieldHeight();
    double myX = this.owner.getX();
    double myY = this.owner.getY();
    double newX = 0;
    double newY = 0;
    boolean state = false;

    Random random = new Random();

    int minMax = (int) ((random.nextInt(WALL_OFFSET_RANDOM_RANGE)) * random.nextDouble());
    int offset = Math.min(MAX_WALL_OFFSET, Math.max(MIN_WALL_OFFSET, minMax));

    if (myX > battleFieldWidth - offset) {
      newX = myX - offset;
      newY = myY;
      state = true;
    }
    if (myX < offset) {
      newX = myX + offset;
      newY = myY;
      state = true;
    }

    if (myY > battleFieldHeight - offset) {
      newY = myY - offset;
      newX = myX;
      state = true;
    }
    if (myY < offset) {
      newY = myY + offset;
      newX = myX;
      state = true;
    }

    if (state) {
      this.nearWall = true;
      this.goTo(new Point2D.Double(newX, newY));
    } else {
      this.nearWall = false;
    }
  }
}
