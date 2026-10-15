#include "main.h"
#include "motorCommand.h"
#include "quadEncoder.h"
#include "captDistIR.h"
#include "VL53L0X.h"
#include "groveLCD.h"
#include "timers.h"
#define ARRAY_LEN 100
#define SAMPLING_PERIOD_ms 5
#define FIND_MOTOR_INIT_POS 0

//################################################
#define EX1 1
#define EX2 2
#define EX3 3

#define SYNCHRO_EX EX1
//################################################
//################################################
// PARAMETRE A MODIFIER EN FONCTION DU N° ROBOT
#define ROS_DOMAIN_ID 5
//################################################
extern UART_HandleTypeDef huart1;
extern UART_HandleTypeDef huart2;
extern DMA_HandleTypeDef hdma_usart1_rx;
extern DMA_HandleTypeDef hdma_usart1_tx;
extern DMA_HandleTypeDef hdma_usart2_rx;
extern DMA_HandleTypeDef hdma_usart2_tx;

extern I2C_HandleTypeDef hi2c1;

// PARAMETRE SYSTEME SYNCHRO
// 0 = Random, 1 Manual, 2 Target
#define SYNCHRO 0

/* Definitions for defaultTask */
osThreadId_t defaultTaskHandle;
const osThreadAttr_t defaultTask_attributes = { .name = "defaultTask",
		.stack_size = 3000 * 4, .priority = (osPriority_t) osPriorityNormal, };

// Déclaration des objets synchronisants !! Ne pas oublier de les créer
xSemaphoreHandle xSemaphore = NULL;
xQueueHandle qh = NULL;
static TimerHandle_t xRandomTimer;
static void randomTimerCallback(TimerHandle_t xTimer);
struct AMessage // Exemple de type de message pour queues, on peut mettre ce qu'on veut
{
	char command;
	int data;
};
void SystemClock_Config(void);
void microros_task(void *argument);
uint16_t mes_vl53 = 0;

int Left_first_index_reached = 0;
int Right_first_index_reached = 0;

//========================================================================
#define TRACKING_DEADZONE 30
volatile int tracking_x = 0;

char last_command = 'S';
int motorSpeed = 500;
int tab_speed[100];
int tab_speed2[100];
int tab_distIR[2];
volatile int distB = 0;
volatile int distL = 0;
volatile int distR = 0;
int distF;
int compteur = 0;
int obstacleCooldown = 0;
static char lastObstacleCmd = 0;
int token =0;


typedef enum {
	MODE_MANUAL, MODE_RANDOM, MODE_TRACKING
} RobotMode;

volatile RobotMode currentMode = MODE_MANUAL;

static void task_Sensor(void *pvParameters) {
	struct AMessage pxMessage;
	for (;;) {
		HAL_GPIO_WritePin(GPIOB, GPIO_PIN_4, 0);
		captDistIR_Get(tab_distIR);
		distL = captDistIR_ToCm(tab_distIR[0]);
		distR = captDistIR_ToCm(tab_distIR[1]);

		if (distL > 80)
			distL = 80;
		if (distR > 80)
			distR = 80;

		distB = (int) (VL53L0X_readRangeSingleMillimeters() / 10);
		if (currentMode == MODE_RANDOM) {
			if (compteur >= 600) {
				compteur = 0;
				int random = rand() % 5;
				switch (random) {
				case 0:
					pxMessage.command = 'R';
					break;
				case 1:
					pxMessage.command = 'L';
					break;
				case 2:
					pxMessage.command = 'B';
					break;
				case 3:
					pxMessage.command = 'F';
					break;
				case 4:
					pxMessage.command = 'S';
					break;
				}
				pxMessage.data = 40;
				xQueueSend(qh, &pxMessage, 0);
				//xSemaphoreGive(xSemaphore);
			}
			compteur++;

			if (distL <= 40 || distR <= 40 || distB <= 40) {
				char cmd;
				if (distL <= 40 && distR <= 40) {
					pxMessage.command = 'B';
					pxMessage.data = distL;
				} else {
					if (distL <= 40) {
						pxMessage.command = 'R';
						pxMessage.data = distL;
					}
					if (distR <= 40) {
						pxMessage.command = 'L';
						pxMessage.data = distR;
					}
				}
				if (distB <= 40) {
					pxMessage.command = 'F';
					pxMessage.data = distB;
				}
				xQueueSend(qh, &pxMessage, 0);
			}

		}
		vTaskDelay(pdMS_TO_TICKS(SAMPLING_PERIOD_ms));
		xSemaphoreGive(xSemaphore);
	}
}

static void task_Manual(void *pvParameters) {
	struct AMessage pxRxedMessage;

	for (;;) {
		if (currentMode == MODE_MANUAL) {
			if (xQueueReceive(qh, &pxRxedMessage, 0) == pdPASS) {
				last_command = pxRxedMessage.command;
			}
			switch (last_command) {
			case 'F':
				moveForward(motorSpeed);
				break;

			case 'B':
				moveBackward(motorSpeed);
				break;

			case 'L':
				turnLeft(motorSpeed);
				break;

			case 'R':
				turnRight(motorSpeed);
				break;

			case 'S':
				stop();
				break;

			default:
				break;
			}
		}
		vTaskDelay(pdMS_TO_TICKS(10));
		xSemaphoreGive(xSemaphore);
	}
}

static void task_Random(void *pvParameters) {
	struct AMessage pxRxedMessage;

	for (;;) {
		if (currentMode == MODE_RANDOM) {
			if (xSemaphoreTake(xSemaphore, 0) == pdPASS) {
				if (xQueueReceive(qh, &pxRxedMessage, 0) == pdPASS) {
					last_command = pxRxedMessage.command;
				}
				switch (last_command) {
				case 'F':
					stop();
					moveForward(motorSpeed);
					break;

				case 'B':
					stop();
					moveBackward(motorSpeed);
					break;

				case 'L':
					stop();
					turnLeft(motorSpeed);
					break;

				case 'R':
					stop();
					turnRight(motorSpeed);
					break;

				case 'S':
					stop();
					break;

				default:
					break;
				}
			}
		}
		vTaskDelay(pdMS_TO_TICKS(10));
		xSemaphoreGive(xSemaphore);
	}
}

static void task_Tracking(void *pvParameters) {
	for (;;) {
		if (currentMode == MODE_TRACKING) {
			// /camera/error_x contient déjà
			// l'écart entre le centre de l'image
			// et le barycentre de la couleur
			if (xSemaphoreTake(xSemaphore, 0) == pdPASS) {
				if (tracking_x > TRACKING_DEADZONE) {
					turnRight(motorSpeed);
				} else if (tracking_x < -TRACKING_DEADZONE) {
					turnLeft(motorSpeed);
				} else {
					moveForward(motorSpeed);
				}
			}
		}
		vTaskDelay(pdMS_TO_TICKS(10));
		xSemaphoreGive(xSemaphore);
	}
}

static void task_Print(void *pvParameters) {
	for (;;) {
		if (xSemaphoreTake(xSemaphore, 0) == pdPASS || token >=1) {
			token=0;
			if (currentMode == MODE_MANUAL) {
				groveLCD_setCursor(0, 0);
				groveLCD_term_printf("Mode");
				groveLCD_setCursor(0, 1);
				groveLCD_term_printf("Manual");

			}
			if (currentMode == MODE_RANDOM) {
				groveLCD_setCursor(0, 0);
				groveLCD_term_printf("Mode");
				groveLCD_setCursor(0, 1);
				groveLCD_term_printf("Random");

			}
			if (currentMode == MODE_TRACKING) {
				//groveLCD_clear();
				groveLCD_setCursor(0, 0);
				groveLCD_term_printf("Mode");
				groveLCD_setCursor(0, 1);
				groveLCD_term_printf("TRACKK");

			}
		}
		vTaskDelay(pdMS_TO_TICKS(10));
		xSemaphoreGive(xSemaphore);
	}
}
//#########################################################################
// Exemple commandes :
/*
 * ros2 topic pub --once /command/move std_msgs/msg/String "{data: F}"
 *
 * ros2 topic pub --once /command/speed std_msgs/msg/Int32 "{data: 750}"
 *
 * */

//=========================================================================
int main(void) {
	int ret = 0;
	int tab_dist[2];

	HAL_Init();
	SystemClock_Config();
	MX_GPIO_Init();
	MX_DMA_Init();
	MX_USART1_UART_Init();
	MX_USART2_UART_Init();
	MX_I2C1_Init();
	groveLCD_begin(16, 2, 0);
	HAL_Delay(100);

	motorCommand_Init();
	quadEncoder_Init();
	captDistIR_Init();

	HAL_Delay(500);
	VL53L0X_init();

	ret = VL53L0X_validateInterface();
	VL53L0X_startContinuous(0);
	HAL_Delay(50);

#if FIND_MOTOR_INIT_POS

  int16_t speed=0;
// RECHERCHE DE LA POSITION INITIALE ( 1er signal 'index' du capteur )
// Evite une erreur pour une mesure de vitesse 
	Left_first_index_reached = 0;
	 while( Left_first_index_reached != 1 )
	 {
		motorLeft_SetDuty(130);
		HAL_Delay(SAMPLING_PERIOD_ms);
		speed = quadEncoder_GetSpeedL();
	 }

	Right_first_index_reached = 0;
	 while( Right_first_index_reached != 1 )
	 {
		motorRight_SetDuty(130);
		HAL_Delay(SAMPLING_PERIOD_ms);
		speed = quadEncoder_GetSpeedR();
	 }

	 motorLeft_SetDuty(100);
	 motorRight_SetDuty(100);
	 HAL_Delay(200);

	 speed = quadEncoder_GetSpeedL();
	 speed = quadEncoder_GetSpeedR();
#endif

	osKernelInitialize();
	vSemaphoreCreateBinary(xSemaphore);
	qh = xQueueCreate(1, sizeof(struct AMessage));

	xTaskCreate(microros_task, (const portCHAR*) "microros_task",
			3000 /* stack size */,
			NULL, 27,
			NULL);

// PARAMETRE SYSTEME SYNCHRO
// 0 = Random, 1 Manual, 2 Target
	xTaskCreate(task_Sensor, (const portCHAR*) "task sensor", 128,
	NULL, 24,
	NULL);
	xTaskCreate(task_Manual, (const portCHAR*) "task manual", 128,
	NULL, 26,
	NULL);
	xTaskCreate(task_Random, (const portCHAR*) "task random", 128,
	NULL, 23,
	NULL);
	xTaskCreate(task_Tracking, (const portCHAR*) "task tracking", 128,
	NULL, 25,
	NULL);
	xTaskCreate(task_Print, (const portCHAR*) "task tracking", 128,
	NULL, 22,
	NULL);

	osKernelStart();
	while (1) {
	}

}
//=========================================================================
bool cubemx_transport_open(struct uxrCustomTransport *transport);
bool cubemx_transport_close(struct uxrCustomTransport *transport);
size_t cubemx_transport_write(struct uxrCustomTransport *transport,
		const uint8_t *buf, size_t len, uint8_t *err);
size_t cubemx_transport_read(struct uxrCustomTransport *transport, uint8_t *buf,
		size_t len, int timeout, uint8_t *err);

void* microros_allocate(size_t size, void *state);
void microros_deallocate(void *pointer, void *state);
void* microros_reallocate(void *pointer, size_t size, void *state);
void* microros_zero_allocate(size_t number_of_elements, size_t size_of_element,
		void *state);

void clearCommandQueue(void) {
	struct AMessage message;

	while (xQueueReceive(qh, &message, 0) == pdPASS) {
	}

	while (xSemaphoreTake(xSemaphore, 0) == pdPASS) {
	}
}

void subscription_callback(const void *msgin) {
	const std_msgs__msg__String *msg = (const std_msgs__msg__String*) msgin;

	char command = msg->data.data[0];
	/*
	 * =========================
	 * CHANGEMENT DE MODE
	 * =========================
	 */
	if (command == 'M') {
		stop();
		currentMode = MODE_MANUAL;
		clearCommandQueue();
		last_command = 'S';
		token =1;
		return;
	}
	if (command == 'A') {
		stop();
		currentMode = MODE_RANDOM;
		clearCommandQueue();
		last_command = 'S';
		compteur = 0;
		token =1;
		return;
	}
	if (command == 'T') {
		stop();
		currentMode = MODE_TRACKING;
		clearCommandQueue();
		last_command = 'S';
		token =1;
		return;
	}
	/*
	 * =========================
	 * COMMANDES MANUELLES
	 * =========================
	 */
	if (currentMode == MODE_MANUAL) {
		struct AMessage message;
		message.command = command;
		xQueueSend(qh, &message, 0);
	}
}

void speed_callback(const void *msgin) {
	const std_msgs__msg__Int32 *msg = (const std_msgs__msg__Int32*) msgin;

	motorSpeed = msg->data;
}

void tracking_x_callback(const void *msgin) {
	const std_msgs__msg__Int32 *msg = (const std_msgs__msg__Int32*) msgin;

	tracking_x = msg->data;
}
void microros_task(void *argument) {
	//====================================================
	// TRANSPORT MICRO-ROS
	//====================================================
	rmw_uros_set_custom_transport(
	true, (void*) &huart1, cubemx_transport_open, cubemx_transport_close,
			cubemx_transport_write, cubemx_transport_read);

	//====================================================
	// ALLOCATEUR
	//====================================================
	rcl_allocator_t freeRTOS_allocator =
			rcutils_get_zero_initialized_allocator();

	freeRTOS_allocator.allocate = microros_allocate;
	freeRTOS_allocator.deallocate = microros_deallocate;
	freeRTOS_allocator.reallocate = microros_reallocate;
	freeRTOS_allocator.zero_allocate = microros_zero_allocate;

	rcutils_set_default_allocator(&freeRTOS_allocator);

	//====================================================
	// SUPPORT MICRO-ROS
	//====================================================
	rclc_support_t support;

	rcl_allocator_t allocator =
	rcl_get_default_allocator();

	rcl_init_options_t init_options = rcl_get_zero_initialized_init_options();

	rcl_init_options_init(&init_options, allocator);

	rcl_init_options_set_domain_id(&init_options,
	ROS_DOMAIN_ID);

	rclc_support_init_with_options(&support, 0,
	NULL, &init_options, &allocator);

	//====================================================
	// NODE
	//====================================================
	rcl_node_t node;

	rclc_node_init_default(&node, "STM32_Node", "", &support);

	//====================================================
	// ================= COMMAND =========================
	// ROS -> STM32
	//====================================================

	// Commande de déplacement
	rcl_subscription_t command_subscriber;
	std_msgs__msg__String command_msg;

	rclc_subscription_init_default(&command_subscriber, &node,
			ROSIDL_GET_MSG_TYPE_SUPPORT(std_msgs, msg, String),
			"/command/move");

	// Consigne de vitesse
	rcl_subscription_t speed_subscriber;
	std_msgs__msg__Int32 speed_msg;

	rclc_subscription_init_default(&speed_subscriber, &node,
			ROSIDL_GET_MSG_TYPE_SUPPORT(std_msgs, msg, Int32),
			"/command/speed");

	//====================================================
	// ================= SENSOR ==========================
	// STM32 -> ROS
	//====================================================

	// Publishers distances
	rcl_publisher_t sensor_vl53_publisher;
	rcl_publisher_t sensor_ir_left_publisher;
	rcl_publisher_t sensor_ir_right_publisher;

	std_msgs__msg__Int32 sensor_vl53_msg;
	std_msgs__msg__Int32 sensor_ir_left_msg;
	std_msgs__msg__Int32 sensor_ir_right_msg;

	//====================================================
	// ================= VITESSE =========================
	// STM32 -> ROS
	//====================================================

	rcl_publisher_t speed_publisher;
	std_msgs__msg__Int32 robot_speed_msg;

	//====================================================
	// ================= TRACKING ========================
	// ROS -> STM32
	//====================================================

	rcl_subscription_t tracking_x_subscriber;
	std_msgs__msg__Int32 tracking_x_msg;

	//====================================================
	// PUBLISHER VL53
	//====================================================

	rclc_publisher_init_default(&sensor_vl53_publisher, &node,
			ROSIDL_GET_MSG_TYPE_SUPPORT(std_msgs, msg, Int32),
			"/sensor/dist_back");

	//====================================================
	// PUBLISHER IR GAUCHE
	//====================================================

	rclc_publisher_init_default(&sensor_ir_left_publisher, &node,
			ROSIDL_GET_MSG_TYPE_SUPPORT(std_msgs, msg, Int32),
			"/sensor/dist_left");

	//====================================================
	// PUBLISHER IR DROITE
	//====================================================

	rclc_publisher_init_default(&sensor_ir_right_publisher, &node,
			ROSIDL_GET_MSG_TYPE_SUPPORT(std_msgs, msg, Int32),
			"/sensor/dist_right");

	//====================================================
	// PUBLISHER VITESSE
	//====================================================

	rclc_publisher_init_default(&speed_publisher, &node,
			ROSIDL_GET_MSG_TYPE_SUPPORT(std_msgs, msg, Int32), "/robot/speed");

	//====================================================
	// SUBSCRIBER TRACKING X
	//====================================================

	rclc_subscription_init_default(&tracking_x_subscriber, &node,
			ROSIDL_GET_MSG_TYPE_SUPPORT(std_msgs, msg, Int32),
			"/camera/error_x");

	//====================================================
	// ALLOCATION MESSAGE STRING
	//====================================================

	command_msg.data.data = (char*) malloc(ARRAY_LEN);
	command_msg.data.size = 0;
	command_msg.data.capacity = ARRAY_LEN;

	//====================================================
	// EXECUTOR
	//====================================================

	rclc_executor_t executor;
	rclc_executor_init(&executor, &support.context, 3, &allocator);
	// Commande déplacement
	rclc_executor_add_subscription(&executor, &command_subscriber, &command_msg,
			&subscription_callback, ON_NEW_DATA);
	// Consigne vitesse
	rclc_executor_add_subscription(&executor, &speed_subscriber, &speed_msg,
			&speed_callback, ON_NEW_DATA);
	// Tracking
	rclc_executor_add_subscription(&executor, &tracking_x_subscriber,
			&tracking_x_msg, &tracking_x_callback, ON_NEW_DATA);

	//====================================================
	// BOUCLE PRINCIPALE
	//====================================================
	for (;;) {
		//================================================
		// PUBLICATION DES DISTANCES
		//================================================
		// Distance arrière
		sensor_vl53_msg.data = distB;
		rcl_publish(&sensor_vl53_publisher, &sensor_vl53_msg,
		NULL);
		// Distance gauche
		sensor_ir_left_msg.data = distL;
		rcl_publish(&sensor_ir_left_publisher, &sensor_ir_left_msg,
		NULL);
		// Distance droite
		sensor_ir_right_msg.data = distR;
		rcl_publish(&sensor_ir_right_publisher, &sensor_ir_right_msg,
		NULL);

		//================================================
		// PUBLICATION DE LA VITESSE REELLE
		//================================================
		int speed_left;
		int speed_right;
		int speed_average;
		speed_left = quadEncoder_GetSpeedL();
		speed_right = quadEncoder_GetSpeedR();
		speed_average = (speed_left + speed_right) / 2;
		robot_speed_msg.data = speed_average;
		rcl_publish(&speed_publisher, &robot_speed_msg,
		NULL);
		//================================================
		// TRAITEMENT DES COMMANDES ROS2
		//================================================
		rclc_executor_spin_some(&executor,
		RCL_MS_TO_NS(1));
		//================================================
		// PERIODE DE PUBLICATION
		//================================================
		osDelay(20);
	}
}

//=========================================================================
/**
 * @brief  Period elapsed callback in non blocking mode
 * @note   This function is called  when TIM1 interrupt took place, inside
 * HAL_TIM_IRQHandler(). It makes a direct call to HAL_IncTick() to increment
 * a global variable "uwTick" used as application time base.
 * @param  htim : TIM handle
 * @retval None
 */
void HAL_TIM_PeriodElapsedCallback(TIM_HandleTypeDef *htim) {
	if (htim->Instance == TIM4) {
		HAL_IncTick();
	}
}
//=========================================================================
void Error_Handler(void) {
	__disable_irq();
	while (1) {
	}
}
//=========================================================================
#ifdef  USE_FULL_ASSERT
/**
  * @brief  Reports the name of the source file and the source line number
  *         where the assert_param error has occurred.
  * @param  file: pointer to the source file name
  * @param  line: assert_param error line source number
  * @retval None
  */
void assert_failed(uint8_t *file, uint32_t line)
{
  /* USER CODE BEGIN 6 */
  /* User can add his own implementation to report the file name and line number,
     ex: printf("Wrong parameters value: file %s on line %d\r\n", file, line) */
  /* USER CODE END 6 */
}
#endif /* USE_FULL_ASSERT */
